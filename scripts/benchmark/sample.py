#!/usr/bin/env python3
"""对 start.sh 的 Linux/JDK 25 进程每秒采一行。错误走 stderr，仅完整样本进入 CSV。"""
import argparse
import csv
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import shutil
import signal
import re
import selectors
import stat
import subprocess
import tempfile
import time
import sys
from contextlib import ExitStack
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import build_opener, ProxyHandler

TICKS = os.sysconf("SC_CLK_TCK")
PAGE_SIZE = os.sysconf("SC_PAGE_SIZE")
PG_QUERY = Path(__file__).with_name("sample.sql").read_text()
PG_FIELDS = ("pg_active", "pg_idle", "pg_idle_in_transaction", "pg_xact_commit",
             "pg_xact_rollback", "pg_temp_files", "pg_temp_bytes", "wal_position")
LOCAL_HTTP = build_opener(ProxyHandler({}))


def process_stat(pid):
    # comm 可能含空格或右括号；尾部从 Linux /proc 的第 3 个字段开始。
    fields = Path(f"/proc/{pid}/stat").read_text().rsplit(")", 1)[1].split()
    return int(fields[11]) + int(fields[12]), int(fields[21]) * PAGE_SIZE, int(fields[19])


def metric_data(port, name, *tags):
    query = urlencode([("tag", tag) for tag in tags])
    url = f"http://127.0.0.1:{port}/actuator/metrics/{name}?{query}"
    with LOCAL_HTTP.open(url, timeout=4) as response:
        return json.load(response)


def metric(port, name, *tags, statistic="VALUE", optional=False):
    try:
        data = metric_data(port, name, *tags)
    except HTTPError as error:
        if optional and error.code == 404:
            return None
        raise
    value = next((item["value"] for item in data["measurements"]
                  if item["statistic"] == statistic), None)
    if value is None and not optional:
        raise ValueError(f"{name} 缺少 {statistic}")
    return value


def old_gen_pool(data):
    pools = next((tag["values"] for tag in data.get("availableTags", []) if tag["tag"] == "id"), [])
    old = [pool for pool in pools if re.search(r"old|tenured", pool, re.IGNORECASE)]
    return old[0] if len(old) == 1 else None


def cgroup_cpu_file(pid):
    if not pid:
        return None
    try:
        cgroup = next(line.split(":", 2)[2] for line in Path(f"/proc/{pid}/cgroup").read_text().splitlines()
                      if line.startswith("0::"))
        for line in Path("/proc/self/mountinfo").read_text().splitlines():
            before, after = line.split(" - ", 1)
            fields = before.split()
            if after.split()[0] == "cgroup2":
                root, mount = (re.sub(r"\\([0-7]{3})", lambda m: chr(int(m[1], 8)), p)
                               for p in (fields[3], fields[4]))
                if cgroup == root or cgroup.startswith(root.rstrip("/") + "/"):
                    return Path(mount) / cgroup[len(root):].lstrip("/") / "cpu.stat"
    except (OSError, StopIteration, ValueError):
        pass
    return None


def cgroup_cpu_seconds(path):
    try:
        return int(dict(line.split() for line in path.read_text().splitlines())["usage_usec"]) / 1_000_000
    except (OSError, AttributeError, KeyError, ValueError):
        return None

def pg_cpu_seconds(path, pid, boot):
    if boot is None:
        return None
    try:
        if process_stat(pid)[2] == boot:
            return cgroup_cpu_seconds(path)
    except (OSError, ValueError, IndexError):
        pass
    return None


class AllocationCounter:
    def __init__(self, java, pid):
        self.process = subprocess.Popen([str(java), "--add-modules", "jdk.attach",
                                         str(Path(__file__).with_name("AllocationCounter.java")), str(pid)],
                                        stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True, bufsize=1)
        self.selector = selectors.DefaultSelector()
        self.selector.register(self.process.stdout, selectors.EVENT_READ)
        try:
            if self.readline() != "READY":
                raise RuntimeError("本机 JMX 分配量读取器启动失败")
        except Exception:
            self.close()
            raise

    def readline(self):
        if not self.selector.select(15):
            raise TimeoutError("本机 JMX 分配量读取超时")
        return self.process.stdout.readline().strip()

    def value(self):
        self.process.stdin.write("sample\n")
        self.process.stdin.flush()
        result = int(self.readline())
        return result if result >= 0 else None

    def close(self):
        self.selector.close()
        self.process.terminate()
        try:
            self.process.wait(timeout=3)
        except subprocess.TimeoutExpired:
            self.process.kill()
            self.process.wait()
        self.process.stdin.close()
        self.process.stdout.close()


def virtual_threads(jcmd, pid, dump):
    # ThreadMXBean 只统计平台线程。JDK 25 的 JSON 快照也包含已卸载、等待中的虚拟线程。
    subprocess.run([jcmd, str(pid), "Thread.dump_to_file", "-format=json", dump],
                   stdout=subprocess.DEVNULL, check=True, timeout=10)
    try:
        with dump.open() as source:
            containers = json.load(source)["threadDump"]["threadContainers"]
        return sum(thread.get("virtual", False) for group in containers for thread in group["threads"])
    finally:
        dump.unlink(missing_ok=True)


def pg_stats(port, password):
    args = ["psql", "-X", "-w", "-qAt", "-F,", "-v", "ON_ERROR_STOP=1", "-h", "127.0.0.1",
            "-p", str(port), "-U", "student_union_perf", "-d", "postgres", "-c", PG_QUERY]
    result = subprocess.check_output(args, text=True, timeout=5, env={
        "PATH": os.environ["PATH"], "PGPASSWORD": password, "PGCONNECT_TIMEOUT": "3"})
    return dict(zip(PG_FIELDS, map(int, result.strip().split(",")), strict=True))


def allocated(path):
    # 任务完成时可能并发回收 scratch；忽略在两次 stat 之间消失的子项。
    try:
        info = path.lstat()
        own = info.st_blocks * 512
        if stat.S_ISDIR(info.st_mode):
            return own + sum(allocated(child) for child in path.iterdir())
        return own
    except FileNotFoundError:
        return 0


def collect(args):
    run = json.loads((args.run / "run.json").read_text())
    pid, http = run["pid"], run["http_port"]
    if Path(f"/proc/{pid}/cwd").resolve(strict=True) != args.run.resolve():
        raise RuntimeError("目标进程与实验目录不匹配")
    password = os.environ["PERF_DB_PASSWORD"]
    jcmd = Path(f"/proc/{pid}/exe").resolve().with_name("jcmd")
    pool = old_gen_pool(metric_data(http, "jvm.memory.used", "area:heap"))
    print(f"老年代内存池: {pool or '不可用（未识别或存在多个候选）'}", file=sys.stderr)
    pg_pid = run.get("pg_container_pid")
    pg_cpu = cgroup_cpu_file(pg_pid)
    try:
        pg_boot = process_stat(pg_pid)[2] if pg_pid else None
    except (OSError, ValueError, IndexError):
        pg_boot = None
    if pg_cpu_seconds(pg_cpu, pg_pid, pg_boot) is None:
        print("PG 容器 cgroup CPU 累计值不可用", file=sys.stderr)
    start_wal = pg_stats(run["db_port"], password)["wal_position"]
    peaks = {}
    stopping = False

    def stop(_signum, _frame):
        nonlocal stopping
        stopping = True

    signal.signal(signal.SIGTERM, stop)
    signal.signal(signal.SIGINT, stop)
    with ExitStack() as stack:
        scratch = stack.enter_context(tempfile.TemporaryDirectory(prefix="su-perf-threads-", dir="/tmp"))
        out = stack.enter_context(args.output.open("x", newline=""))
        counter = None
        try:
            counter = AllocationCounter(jcmd.with_name("java"), pid)
            stack.callback(counter.close)
        except (OSError, RuntimeError, TimeoutError) as error:
            print(f"JVM 累计分配量不可用: {error}", file=sys.stderr)
        previous_ticks, _, boot = process_stat(pid)
        started = previous = time.monotonic()
        deadline = started + 1
        writer = None
        count = 0
        while not stopping and (args.samples is None or count < args.samples):
            time.sleep(max(0, deadline - time.monotonic()))
            if stopping:
                break
            now = time.monotonic()
            ticks, rss, current_boot = process_stat(pid)
            if boot != current_boot:
                raise RuntimeError("被采样 PID 已被其他进程复用")
            row = {
                "utc": datetime.now(timezone.utc).isoformat(timespec="milliseconds"),
                "elapsed_s": round(now - started, 3),
                "process_cpu_pct": round(100 * (ticks - previous_ticks) / TICKS / (now - previous), 2),
                "process_rss_bytes": rss,
                "heap_used_bytes": metric(http, "jvm.memory.used", "area:heap"),
                "old_gen_used_bytes": metric(http, "jvm.memory.used", f"id:{pool}") if pool else None,
                "platform_live_threads": metric(http, "jvm.threads.live"),
                "virtual_live_threads": virtual_threads(jcmd, pid, Path(scratch) / "threads.json"),
                "process_cpu_seconds_total": ticks / TICKS,
                "pg_container_cpu_seconds_total": pg_cpu_seconds(pg_cpu, pg_pid, pg_boot),
                "hikari_active": metric(http, "hikaricp.connections.active", optional=True),
                "hikari_pending": metric(http, "hikaricp.connections.pending", optional=True),
            }
            try:
                usage = metric_data(http, "hikaricp.connections.usage")
                usage = {item["statistic"]: item["value"] for item in usage["measurements"]}
            except HTTPError as error:
                if error.code != 404:
                    raise
                usage = {}
            row["hikari_usage_count"] = usage.get("COUNT")
            row["hikari_usage_total_seconds"] = usage.get("TOTAL_TIME")
            try:
                row["jvm_allocated_bytes_total"] = counter.value() if counter else None
            except (OSError, ValueError, TimeoutError) as error:
                print(f"JVM 累计分配量不可用: {error}", file=sys.stderr)
                counter = None
            previous_ticks, previous = ticks, now
            for name, size in (("tmp_fs", shutil.disk_usage("/tmp").used),
                               ("jvm_tmp", allocated(Path(run["jvm_tmp"]))),
                               ("work", allocated(args.run / "work"))):
                peaks[name] = max(peaks.get(name, 0), size)
                row[f"{name}_used_bytes"] = size
                row[f"{name}_peak_bytes"] = peaks[name]
            pg = pg_stats(run["db_port"], password)
            wal = pg.pop("wal_position")
            row.update(pg, wal_bytes_since_start=wal - start_wal)
            if writer is None:
                writer = csv.DictWriter(out, fieldnames=list(row))
                writer.writeheader()
            writer.writerow(row)
            out.flush()
            count += 1
            # 以单调时钟对齐整秒，慢样本跳过错过的刻度，保留真实 elapsed_s。
            deadline = started + int(time.monotonic() - started) + 1


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run", type=Path, help="start.sh 创建的实验目录")
    parser.add_argument("--samples", type=int, help="取得指定样本数后退出，默认持续至 SIGTERM/Ctrl-C")
    parser.add_argument("--output", type=Path, help="CSV 路径，默认实验目录下的 metrics.csv")
    args = parser.parse_args()
    if args.samples is not None and args.samples < 1:
        parser.error("--samples 须为正数")
    args.output = args.output or args.run / "metrics.csv"
    collect(args)
