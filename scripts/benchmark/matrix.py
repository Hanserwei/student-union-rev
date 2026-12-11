#!/usr/bin/env python3
"""按条件串行运行节点 5。每次使用新 JVM、重建的专属数据库和独立证据目录。"""
import argparse
from contextlib import contextmanager, nullcontext, suppress
import json
import os
from pathlib import Path
import secrets
import shutil
import signal
import subprocess
import sys
import tempfile
import time
from urllib.request import ProxyHandler, build_opener

BENCH = Path(__file__).resolve().parent
REPO = BENCH.parent.parent
GC = ('G1', 'PARALLEL', 'ZGC', 'GEN_SHENANDOAH')
LOCAL_HTTP = build_opener(ProxyHandler({}))
KNOBS = {'read_strategy': 'PERF_READ_STRATEGY', 'fetch_size': 'PERF_FETCH_SIZE', 'sheet_rows': 'PERF_SHEET_ROWS',
         'write_strategy': 'PERF_WRITE_STRATEGY', 'batch_size': 'PERF_BATCH_SIZE', 'gc': 'PERF_GC',
         'export_concurrency': 'PERF_EXPORT_CONCURRENCY', 'import_concurrency': 'PERF_IMPORT_CONCURRENCY'}


def export(rows, fmt='XLSX', label='export'):
    return dict(label=label, kind='export', rows=rows, format=fmt)


def ingest(rows, kind='import', label='import', day=0):
    folder = str(rows) + (f'-day{day}' if day else '')
    ext = 'csv' if kind == 'sync' else 'xlsx'
    return dict(label=label, kind=kind, rows=rows, day_offset=day, sample=f'../../inputs/{folder}/speech-samples.{ext}')


def case(group, key, *jobs, **changes):
    config = dict(id=f'{group.lower()}-{key}', group=group, jobs=list(jobs), heap='1g', gc='G1',
                  read_strategy='KEYSET', fetch_size=2000, sheet_rows=500000, write_strategy='PG_UNNEST',
                  batch_size=2000, export_concurrency=2, import_concurrency=1, rps=0,
                  seed_rows=max((j['rows'] for j in jobs if j['kind'] == 'export'), default=10000), members=100000)
    return config | changes


def cases():
    for rows in (10000, 100000, 500000, 1000000, 2000000):
        for fmt in ('CSV', 'XLSX'):
            yield case('A', f'{rows:07}-{fmt.lower()}', export(rows, fmt))
    for strategy, fetch in (('CURSOR', 256), ('CURSOR', 2000), ('CURSOR', 5000), ('KEYSET', 2000)):
        yield case('B', f'{strategy.lower()}-{fetch}', export(1000000), read_strategy=strategy, fetch_size=fetch)
    yield case('C', 'sync-10000', ingest(10000, 'sync', 'sync'))
    for rows in (100000, 500000, 1000000):
        for strategy in ('JDBC_BATCH', 'PG_UNNEST'):
            for size in (1000, 3000):
                yield case('C', f'{rows:07}-{strategy.lower()}-{size}', ingest(rows), write_strategy=strategy, batch_size=size)
    for rows in (10000, 20000, 30000, 40000, 50000, 100000, 2000000):
        yield case('D', f'legacy-{rows:07}', dict(label='legacy', kind='legacy', rows=rows), heap='512m', seed_rows=2000000)
    for rows in (1000000, 2000000):
        yield case('D', f'export-{rows}', export(rows), heap='512m')
    for rows in (500000, 1000000):
        yield case('D', f'import-{rows}', ingest(rows), heap='512m')
    for mode, out_slots, in_slots in (('open', 4, 4), ('limited', 2, 1)):
        yield case('E', mode, export(500000, label='export-1'), export(500000, label='export-2'),
                   ingest(500000, label='import-1'), ingest(500000, label='import-2', day=7),
                   rps=30, export_concurrency=out_slots, import_concurrency=in_slots)
    for gc in GC:
        yield case('F1', f'{gc.lower()}-export', export(1000000), gc=gc)
        yield case('F1', f'{gc.lower()}-import', ingest(500000), gc=gc, seed_rows=1000000)
        yield case('F1', f'{gc.lower()}-pair', export(1000000), ingest(500000), gc=gc, sequential=True)
    for gc in GC:
        yield case('F2', gc.lower(), export(1000000), gc=gc, heap='512m')
    for gc in GC:
        yield case('F3', gc.lower(), export(1000000, label='export-1'), export(1000000, label='export-2'), gc=gc, rps=30)


def wait_ready(process, predicate, seconds, description):
    until = time.monotonic() + seconds
    while time.monotonic() < until:
        if process.poll() is not None:
            raise RuntimeError(f'{description}进程提前退出，状态码 {process.returncode}')
        if predicate():
            return
        time.sleep(.2)
    raise TimeoutError(f'等待{description}超时')


def healthy(run, port):
    log = run / 'application.log'
    if not log.is_file() or 'Started StudentUnionApplication' not in log.read_text(errors='replace'):
        return False
    try:
        with LOCAL_HTTP.open(f'http://127.0.0.1:{port}/actuator/health', timeout=3) as response:
            return json.load(response)['status'] == 'UP'
    except OSError:
        return False


@contextmanager
def defer_interrupt():
    # 容器和子进程必须先交给 finally 管理，再响应到达交接点的中断。
    pending = []
    old = {sig: signal.signal(sig, lambda number, _: pending.append(number)) for sig in (signal.SIGINT, signal.SIGTERM)}
    try:
        yield
    finally:
        for sig, handler in old.items():
            signal.signal(sig, handler)
    if pending:
        signal.raise_signal(pending[0])


@contextmanager
def process(args, log, env, accepted=(), cwd=None):
    with (log.open('xb') if log else nullcontext(None)) as out:
        proc = None
        try:
            with defer_interrupt():
                proc = subprocess.Popen(args, env=env, cwd=cwd, stdout=out, stderr=subprocess.STDOUT, start_new_session=True)
            yield proc
        finally:
            if proc is not None:
                with defer_interrupt():
                    if proc.poll() is None:
                        # 常驻采样器和启动器自己先冲刷文件。前台命令中断时，同时通知它的 Java、jstat 等子进程。
                        with suppress(ProcessLookupError):
                            if accepted:
                                proc.terminate()
                            else:
                                os.killpg(proc.pid, signal.SIGTERM)
                    try:
                        result = proc.wait(timeout=120)
                    except subprocess.TimeoutExpired:
                        with suppress(ProcessLookupError):
                            os.killpg(proc.pid, signal.SIGKILL)
                        proc.wait()
                        raise RuntimeError(f'{args[0]} 停止超时，本次证据不完整')
                if accepted and result not in accepted:
                    raise RuntimeError(f'{args[0]} 退出码 {result}，见 {log}')


def command(args, env=None, log=None, *, check=False, cwd=None):
    with process(args, log, env, cwd=cwd) as child:
        status = child.wait()
    if check and status:
        raise subprocess.CalledProcessError(status, args)
    return status


def prepare_inputs(root, configs):
    needed = {(j['rows'], j['day_offset']) for c in configs for j in c['jobs'] if 'sample' in j}
    for rows, day in sorted(needed):
        folder = root / 'inputs' / (str(rows) + (f'-day{day}' if day else ''))
        if not folder.exists():
            command([BENCH / 'generate.sh', folder, str(rows), '100000', '200', str(day)], check=True)
        subprocess.run(['sha256sum', '-c', 'SHA256SUMS'], cwd=folder, check=True, stdout=subprocess.DEVNULL)
        props = dict(line.split('=', 1) for line in (folder / 'samples.properties').read_text().splitlines())
        if any(int(props[k]) != v for k, v in dict(rows=rows, day_offset=day, members=100000, dirty_bps=200).items()):
            raise ValueError(f'{folder} 的输入参数不符')


def run_case(c, directory, scratch, env):
    run = scratch / 'run'
    legacy = c['jobs'][0]['kind'] == 'legacy'
    env = env | {key: str(c[field]) for field, key in KNOBS.items()}
    dest = directory / 'run'
    try:
        with process([BENCH / 'start.sh', run, c['heap']], directory / 'launcher.log', env, (0, 143)) as jvm:
            wait_ready(jvm, lambda: healthy(run, env['PERF_HTTP_PORT']), 120, 'Spring Boot')
            command([BENCH / 'db.sh', 'seed', str(c['seed_rows']), str(c['members'])], env, directory / 'seed.txt', check=True)
            if not legacy:
                with process([BENCH / 'sample.py', run], directory / 'sampler.log', env, (0,)) as sampler:
                    metrics = run / 'metrics.csv'
                    wait_ready(sampler, lambda: metrics.is_file() and metrics.stat().st_size > 0, 60, '采样器')
                    command([sys.executable, BENCH / 'workload.py', directory], env, directory / 'workload.log', cwd=directory, check=True)
                    # 快于一次采样的短任务也需要窗口结束后的实测累计读数。
                    size = metrics.stat().st_size
                    wait_ready(sampler, lambda: metrics.stat().st_size > size, 15, '末次采样')
    finally:
        if run.exists():
            # 同一次下载的服务端副本和 POI scratch 随私有临时目录回收。归档原始观测文件。
            trace = directory / 'migration-run' if legacy else dest
            trace.mkdir()
            for file in run.iterdir():
                if file.is_file():
                    shutil.move(file, trace / file.name)
    if legacy:
        result = command([BENCH / 'legacy-heap.sh', dest, str(c['jobs'][0]['rows']), str(c['sheet_rows'])],
                         env, directory / 'legacy-launcher.log')
        error = (dest / 'stderr.log').read_text()
        if result and (result != 1 or 'java.lang.OutOfMemoryError: Java heap space' not in error):
            raise RuntimeError(f'传统基线异常退出，见 {dest}/stderr.log')
        if not (dest / 'jfr-summary.txt').stat().st_size:
            raise RuntimeError('传统基线缺少完整 JFR')
        shutil.copyfile(dest / 'window.json', directory / 'window.json')
    command([sys.executable, BENCH / 'summarize.py', directory], env, directory / 'summarize.log', check=True)


def execute(root, configs):
    root = root.resolve()
    raw = root / 'raw'
    raw.mkdir(parents=True, exist_ok=True)
    for c in configs:
        if (raw / c['id']).exists():
            raise FileExistsError(raw / c['id'])
    prepare_inputs(root, configs)
    if not os.environ.get('PERF_BENCHMARK_JAR'):
        command([REPO / 'mvnw', '-q', '-DskipTests', 'package'], cwd=REPO, check=True)
    scratch_root = REPO / 'var/benchmark'
    scratch_root.mkdir(parents=True, exist_ok=True)
    env = os.environ.copy() | {'PERF_DB_PASSWORD': secrets.token_hex(24), 'PERF_ADMIN_PASSWORD': 'Bench9' + secrets.token_hex(16),
                               'PERF_HTTP_PORT': os.getenv('PERF_HTTP_PORT', '18080'), 'PERF_DB_PORT': os.getenv('PERF_DB_PORT', '55432'),
                               'DB_POOL_MAX_SIZE': '20', 'PERF_QUEUE_CAPACITY': '4', 'PERF_UPLOAD_SIZE': '500MB', 'PERF_REQUEST_SIZE': '510MB'}
    owns_db = False
    try:
        for c in configs:
            directory = raw / c['id']
            directory.mkdir(mode=0o700)
            (directory / 'case.json').write_text(json.dumps(c, ensure_ascii=False, indent=2) + '\n')
            print('CASE_START', c['id'], flush=True)
            with defer_interrupt():
                command([BENCH / 'db.sh', 'reset' if owns_db else 'up'], env, directory / 'db-start.log', check=True)
                owns_db = True
            with tempfile.TemporaryDirectory(prefix=c['id'] + '-', dir=scratch_root) as scratch:
                run_case(c, directory, Path(scratch), env)
            print('CASE_COMPLETE', c['id'], flush=True)
    finally:
        if owns_db:
            with defer_interrupt():
                command([BENCH / 'db.sh', 'down'], env, check=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('ids', nargs='*', help='留空执行全部条件')
    parser.add_argument('--list', action='store_true', help='仅列出实验 ID')
    args = parser.parse_args()
    matrix = {c['id']: c for c in cases()}
    if args.list:
        print('\n'.join(matrix))
    elif len(args.ids) != len(set(args.ids)) or set(args.ids) - matrix.keys():
        parser.error('实验 ID 重复或不存在')
    else:
        os.umask(0o077)
        signal.signal(signal.SIGTERM, lambda *_: sys.exit(143))
        execute(args.archive, [matrix[key] for key in (args.ids or matrix)])
