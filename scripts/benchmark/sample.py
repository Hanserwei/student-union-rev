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
import stat
import subprocess
import tempfile
import time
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


def metric(port, name, *tags):
    query = urlencode([("tag", tag) for tag in tags])
    url = f"http://127.0.0.1:{port}/actuator/metrics/{name}?{query}"
    with LOCAL_HTTP.open(url, timeout=4) as response:
        values = json.load(response)["measurements"]
    return int(next(item["value"] for item in values if item["statistic"] == "VALUE"))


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
    start_wal = pg_stats(run["db_port"], password)["wal_position"]
    previous_ticks, _, boot = process_stat(pid)
    started = previous = time.monotonic()
    deadline = started + 1
    peaks = {}
    stopping = False

    def stop(_signum, _frame):
        nonlocal stopping
        stopping = True

    signal.signal(signal.SIGTERM, stop)
    signal.signal(signal.SIGINT, stop)
    with tempfile.TemporaryDirectory(prefix="su-perf-threads-", dir="/tmp") as scratch, args.output.open("x", newline="") as out:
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
                "old_gen_used_bytes": metric(http, "jvm.memory.used", "id:G1 Old Gen"),
                "platform_live_threads": metric(http, "jvm.threads.live"),
                "virtual_live_threads": virtual_threads(jcmd, pid, Path(scratch) / "threads.json"),
            }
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
