#!/usr/bin/env python3
"""从原始归档重建中文报告，不启动负载，也不修改实验产物。"""
import argparse
import csv
import json
from pathlib import Path
import re
import tempfile
from urllib.parse import quote

from matrix import cases as planned_cases
from summarize import timestamp


GROUPS = ('A', 'B', 'C', 'D', 'E', 'F1', 'F2', 'F3')
MANUAL_START = '<!-- manual-observations:start -->'
MANUAL_END = '<!-- manual-observations:end -->'


def load(path):
    return json.loads(path.read_text(encoding='utf-8')) if path.is_file() else None


def get(value, *keys):
    for key in keys:
        if not isinstance(value, dict):
            return None
        value = value.get(key)
    return value


def fmt(value):
    if value is None:
        return 'null'
    if isinstance(value, float):
        value = f'{value:.3g}' if 0 < abs(value) < .001 else f'{value:.3f}'.rstrip('0').rstrip('.')
    return str(value).replace('|', '\\|').replace('\n', ' ')


def link(root, path, label=None):
    if not path.is_file():
        return None
    return f'[{label or path.name}]({quote(path.relative_to(root).as_posix(), safe="/")})'


def sources(root, directory, paths):
    return ' '.join(item for name in paths if (item := link(root, directory / name))) or 'null'


def table(headers, rows):
    return ['| ' + ' | '.join(headers) + ' |', '| ' + ' | '.join('---' for _ in headers) + ' |'] + [
        '| ' + ' | '.join(fmt(value) for value in row) + ' |' for row in rows]


def elapsed(start, end):
    if not start or not end:
        return None
    try:
        seconds = (timestamp(end) - timestamp(start)).total_seconds()
        return seconds if seconds >= 0 else None
    except (ValueError, TypeError):
        return None


def ratio(numerator, denominator, scale=1):
    if isinstance(numerator, (int, float)) and isinstance(denominator, (int, float)) and denominator > 0:
        return numerator / denominator * scale
    return None


def distribution(summary, *path):
    return '/'.join(fmt(get(summary, *path, p)) for p in ('p50', 'p95', 'p99', 'max'))


def metric(summary, name, stat='max'):
    return get(summary, 'metrics', 'fields', name, stat)


def delta(summary, name):
    return get(summary, 'metrics', 'bracket', 'counters', name, 'delta')


def environment(root):
    snapshots = {}
    raw = root / 'raw'
    paths = [raw / name / 'run/environment.txt' for name in ('smoke-g1', 'smoke-zgc')]
    paths = [path for path in paths if path.is_file()]
    if not paths:
        paths = sorted(raw.glob('*/run/environment.txt'))[:1] or sorted(raw.glob('*/migration-run/environment.txt'))[:1]
    for path in paths:
        name = path.parent.parent.name
        lines = path.read_text(encoding='utf-8', errors='replace').splitlines()
        def match(pattern):
            return next((m.group(1) for line in lines if (m := re.match(pattern, line))), None)
        images = match(r'^postgres_image=(.*)$') or ''
        digest = re.search(r'@(sha256:[0-9a-fA-F]+)', images)
        image_id = re.search(r'postgres_image_id=(\S+)', images)
        memory = match(r'^Mem:\s+(\d+)')
        jdk = [line for line in lines if line.startswith(('openjdk ', 'OpenJDK Runtime Environment ', 'OpenJDK 64-Bit Server VM '))]
        disks = []
        for index, line in enumerate(lines):
            if line.startswith('NAME ') and 'MODEL' in line and 'ROTA' in line:
                for row in lines[index + 1:]:
                    if row.startswith(('TARGET ', 'Filesystem ')):
                        break
                    if row.strip():
                        disks.append(row.strip())
                break
        mounts = []
        for index, line in enumerate(lines):
            if line.startswith('TARGET ') and 'FSTYPE' in line and index + 1 < len(lines):
                mounts.append(lines[index + 1].strip())
        fesod = match(r'^BOOT-INF/lib/fesod-sheet-(.+)\.jar$')
        snapshots[name] = {
            'source': path.relative_to(root).as_posix(), 'kernel': match(r'^(Linux .*)$'),
            'captured_utc': match(r'^snapshot_utc=(.*)$'), 'backend_git_commit': match(r'^git_commit=(.*)$'),
            'os': match(r'^PRETTY_NAME="?(.*?)"?$'), 'cpu_model': match(r'^Model name:\s*(.*)$'),
            'available_cpus': int(cpus) if (cpus := match(r'^available_cpus=(\d+)$')) else None,
            'memory_total_bytes': int(memory) if memory is not None else None,
            'disks': disks, 'filesystems': mounts, 'jdk_build': '\n'.join(jdk) if jdk else None,
            'postgres_version': match(r'^(PostgreSQL \d+.*)$'),
            'postgres_image_reference': images.split()[0] if images else None,
            'postgres_image_digest': digest.group(1) if digest else None,
            'postgres_image_id': image_id.group(1) if image_id else None,
            'jar_sha256': match(r'^([0-9a-fA-F]{64})\s+.*\.jar$'), 'fesod_version': fesod,
        }
    result = {'snapshots': snapshots}
    proof = load(root / 'runtime/build-verification.json')
    if proof:
        result['runtime'] = {'jar': 'runtime/' + proof['application_jar'], 'sha256': proof['application_sha256'],
                             'build_evidence': 'runtime/build-verification.json'}
    return result


def cases(root):
    completed, unfinished = [], []
    for directory in sorted((root / 'raw').iterdir()):
        if not directory.is_dir() or 'attempt' in directory.name.lower():
            continue
        try:
            case = load(directory / 'case.json')
            if not isinstance(case, dict) or case.get('group') not in GROUPS:
                continue
            summary = load(directory / 'summary.json')
            jobs = case['jobs']
            legacy = any(job['kind'] == 'legacy' for job in jobs)
            evidence = ('run/exit-code.txt', 'run/stdout.log', 'run/stderr.log') if legacy else ('verification.json',)
            missing = [f for f in (*evidence, 'window.json') if not (directory / f).is_file()]
            if not summary or not jobs or missing:
                unfinished.append([directory.name, '缺少完整摘要、任务或终态证据', sources(root, directory, ['case.json'])])
            elif not legacy and any(job_data(directory, summary, job).get('status') != 'SUCCEEDED' for job in jobs):
                unfinished.append([directory.name, '有任务未成功结束', sources(root, directory, ['case.json', 'summary.json'])])
            else:
                completed.append((directory, case, summary))
        except json.JSONDecodeError:
            unfinished.append([directory.name, 'JSON 文件未完整写出', sources(root, directory, ['case.json'])])
    order = {spec['id']: index for index, spec in enumerate(planned_cases())}
    completed.sort(key=lambda run: order.get(run[1].get('id'), len(order)))
    return completed, unfinished


def name(directory, case):
    return case.get('id', directory.name)


def job_data(directory, summary, job):
    label = job.get('label')
    return (get(summary, 'jobs', label) if label else None) or (load(directory / 'jobs' / f'{label}.json') if label else None) or {}


def job_sources(root, directory, job):
    label = job.get('label')
    paths = ['case.json', 'summary.json', 'window.json', 'verification.json']
    if label:
        paths.append(f'jobs/{label}.json')
    return sources(root, directory, paths)


def job_rate(directory, summary, job):
    data = job_data(directory, summary, job)
    return ratio(data.get('processedRows'), data.get('durationMs'), 1000)


def window(directory, summary):
    return summary.get('window') or load(directory / 'window.json') or {}


def window_rate(directory, case, summary):
    values = [job_data(directory, summary, job).get('processedRows') for job in case.get('jobs', [])]
    times = window(directory, summary)
    if not values or any(not isinstance(x, (int, float)) for x in values):
        return None
    return ratio(sum(values), elapsed(times.get('start'), times.get('end')))


def online(directory):
    return load(directory / 'online.json') or {}


def read_snapshot(path, statistic):
    data = load(path)
    if not isinstance(data, dict):
        return None
    for item in data.get('measurements', []):
        if item.get('statistic', '').upper() == statistic:
            return item.get('value')
    return next((data[key] for key in (statistic, statistic.lower()) if key in data), None)


def legacy_progress(directory):
    found = {}
    for path in (directory / 'stdout.log', directory / 'stderr.log', directory / 'run/stdout.log', directory / 'run/stderr.log'):
        if path.is_file():
            for line in path.read_text(encoding='utf-8', errors='replace').splitlines():
                values = dict(re.findall(r'\b(phase|read_rows|built_rows|serialized_rows)=([^\s]+)', line))
                if values:
                    found.update(values)
    return found


def manual_text(root):
    path = root / 'SUMMARY.md'
    if path.is_file():
        text = path.read_text(encoding='utf-8')
        if MANUAL_START in text and MANUAL_END in text:
            return text.split(MANUAL_START, 1)[1].split(MANUAL_END, 1)[0].strip()
    return ''


def mib(value):
    return ratio(value, 2**20)


def separate(*values):
    return ' / '.join(fmt(v) for v in values)


def transfer_table(root, group, runs):
    rows = []
    for d, c, s in runs:
        verification = load(d / 'verification.json') or {}
        for job in c['jobs']:
            data = job_data(d, s, job)
            detail = verification.get(job['label'], {})
            duration = data.get('durationMs')
            timing = [ratio(duration, 1000), job_rate(d, s, job)]
            evidence = job_sources(root, d, job)
            if group == 'A':
                rows.append([job['rows'], job['format'], *timing, elapsed(data.get('createdAt'), data.get('finishedAt')),
                             detail.get('bytes'), ratio(detail.get('ttfb_seconds'), .001),
                             detail.get('sheets') if job['format'] == 'XLSX' else '—',
                             separate(mib(metric(s, 'heap_used_bytes')), mib(metric(s, 'process_rss_bytes'))), evidence])
            elif group == 'C':
                sync = job['kind'] == 'sync'
                rows.append([job['rows'], '同步逐条' if sync else c['write_strategy'], '—' if sync else c['batch_size'],
                             *timing, ratio(duration, data.get('processedRows')) if sync else '—',
                             verification.get('database_matched_rows'), get(detail, 'receipt', 'rows') if not sync else '—',
                             get(data, 'http_status_counts', '400') if sync else '—', mib(get(s, 'derived_metrics', 'wal', 'delta_bytes')),
                             evidence + ' ' + sources(root, d, ['wal-before.json', 'wal-after.json']) + ' '
                             + (link(root, d / 'jobs' / (job['label'] + '-errors.xlsx'), '回执') or '')])
            elif group == 'D':
                if job['kind'] == 'legacy':
                    continue
                rows.append([job['kind'], job['rows'], data.get('status'), *timing, data.get('failedRows'),
                             mib(metric(s, 'heap_used_bytes')), get(s, 'gc', 'pause_ms', 'max'),
                             evidence + ' ' + sources(root, d, ['run/metrics.csv', 'run/gc.log'])])
            else:
                pauses = s.get('gc', {})
                rows.append([c['gc'], job['kind'], job['rows'], *timing, get(s, 'derived_metrics', 'process_cpu_pct_mean'),
                             delta(s, 'process_cpu_seconds_total'),
                             mib(metric(s, 'process_rss_bytes')), pauses.get('observed_pause_count'),
                             separate(get(pauses, 'pause_ms', 'p99'), get(pauses, 'pause_ms', 'max')), pauses.get('pause_pct'),
                             evidence + ' ' + sources(root, d, ['run/metrics.csv', 'run/gc.log'])])
    headers = {
        'A': ['行数', '格式', '任务秒', '行/秒', '创建至完成秒', '下载字节', '下载 TTFB ms', 'Sheet 数', '堆 / RSS 峰值 MiB'],
        'C': ['行数', '写入方式', '批量', '任务秒', '行/秒', '同步 ms/行', '数据库匹配行', '回执匹配行', '同步 HTTP 400', 'WAL MiB'],
        'D': ['方向', '行数', '终态', '任务秒', '行/秒', '拒绝行', '堆峰值 MiB', 'GC Max ms'],
        'F': ['GC', '方向', '行数', '任务秒', '行/秒', 'CPU 均值 %', '进程 CPU 秒', 'RSS 峰值 MiB', '暂停次数', 'P99 / Max ms', '暂停占比 %'],
    }
    return table(headers[group] + ['证据'], rows)


def database_table(root, runs):
    rows = []
    for d, c, s in runs:
        before, after = d / 'hikari-before.json', d / 'hikari-after.json'
        def difference(statistic):
            first, last = read_snapshot(before, statistic), read_snapshot(after, statistic)
            return last - first if first is not None and last is not None and last >= first else None
        total, count = difference('TOTAL_TIME'), difference('COUNT')
        job = c['jobs'][0]
        rows.append([c['read_strategy'], c['fetch_size'], ratio(job_data(d, s, job).get('durationMs'), 1000),
                     job_rate(d, s, job), count, total, ratio(total, count, 1000),
                     separate(read_snapshot(before, 'MAX'), read_snapshot(after, 'MAX')),
                     metric(s, 'pg_idle_in_transaction'), delta(s, 'pg_temp_bytes'),
                     get(s, 'derived_metrics', 'pg_container_cpu_pct_mean'),
                     separate(mib(metric(s, 'heap_used_bytes', 'min')), mib(metric(s, 'heap_used_bytes'))),
                     sources(root, d, ['jobs/export.json', 'hikari-before.json', 'hikari-after.json', 'run/metrics.csv', 'summary.json'])])
    return table(['读取策略', 'fetch', '任务秒', '行/秒', '归还次数', '持有总秒', '平均持有 ms', '滚动最大秒（前 / 后）',
                  '事务内 idle 峰值', 'PG temp 增量 B', 'PG CPU 均值 %', 'JVM 堆最小 / 峰值 MiB', '证据'], rows)


def legacy_table(root, runs):
    rows = []
    for d, c, s in runs:
        if c['jobs'][0]['kind'] != 'legacy':
            continue
        progress = legacy_progress(d)
        stderr = (d / 'run/stderr.log').read_text()
        failure = next((line.strip() for line in stderr.splitlines() if 'java.lang.OutOfMemoryError' in line), '正常完成')
        rows.append([c['jobs'][0]['rows'], progress.get('phase'), progress.get('read_rows'), progress.get('built_rows'),
                     progress.get('serialized_rows'), (d / 'run/exit-code.txt').read_text().strip(), failure,
                     mib(get(s, 'heap', 'heap_used_bytes', 'max')),
                     sources(root, d, ['run/stdout.log', 'run/stderr.log', 'run/exit-code.txt', 'run/heap.csv', 'run/gc.log', 'run/profile.jfr'])])
    return table(['请求行数', '结束阶段', '读入 List', '已建 Excel 行', '完整序列化行', '退出码', '结果', '堆峰值 MiB', '证据'], rows)


def online_tables(root, runs):
    traffic, pinning = [], []
    for d, c, s in runs:
        o, w = online(d), window(d, s)
        duration = elapsed(w.get('start'), w.get('end'))
        with (d / 'online.csv').open(newline='') as stream:
            dispatches = sum(0 <= float(row['started_s']) <= duration for row in csv.DictReader(stream))
        traffic.append([name(d, c), separate(c['export_concurrency'], c['import_concurrency']), duration,
                        window_rate(d, c, s), separate(ratio(o.get('requests'), duration), ratio(dispatches, duration)),
                        o.get('requests'), o.get('errors'),
                        ratio(o.get('errors'), o.get('requests'), 100), distribution(o, 'latency_ms'),
                        get(o, 'scheduled_latency_ms', 'p99'),
                        separate(metric(s, 'hikari_active'), metric(s, 'hikari_pending')),
                        sources(root, d, ['window.json', 'online.csv', 'online.json', 'run/metrics.csv', 'summary.json'])])
        pins = get(s, 'jfr', 'pinned') or {}
        hotspots = pins.get('hotspots', [])
        pinning.append([name(d, c), pins.get('observed_count'), pins.get('observed_duration_ms'),
                        get(pins, 'duration_ms', 'max'), hotspots[0]['frame'] if hotspots else '—',
                        sources(root, d, ['summary.json', 'jfr-pinned.txt', 'run/profile.jfr'])])
    lines = table(['实验', '导出 / 导入槽', '窗口秒', '批处理行/秒', '计划到达 / 实际发起 RPS', '到达请求数', '错误数', '错误率 %',
                   'HTTP P50 / P95 / P99 / Max ms', '计划到达至完成 P99 ms', 'Hikari active / pending 峰值', '证据'], traffic)
    return lines + ['', '固定时长按事件累加。热点按栈顶方法的累计时长排序，`jfr-pinned.txt` 保留完整栈。', ''] + table(
        ['实验', '固定次数', '累计 ms', '最长 ms', '累计时长最高的栈顶', '证据'], pinning)


def resources(root, runs):
    rows = []
    for d, c, s in runs:
        heap = metric(s, 'heap_used_bytes')
        if heap is None:
            heap = get(s, 'heap', 'heap_used_bytes', 'max')
        rows.append([name(d, c), separate(mib(heap), mib(metric(s, 'old_gen_used_bytes')), mib(metric(s, 'process_rss_bytes'))),
                     separate(get(s, 'derived_metrics', 'process_cpu_pct_mean'), metric(s, 'process_cpu_pct')),
                     mib(get(s, 'derived_metrics', 'allocated_bytes_per_second')),
                     separate(get(s, 'gc', 'observed_pause_count'), get(s, 'gc', 'observed_pause_total_ms'), get(s, 'gc', 'pause_pct')),
                     separate(*(get(s, 'gc', 'pause_ms', p) for p in ('p95', 'p99', 'max'))),
                     separate(*(mib(metric(s, f'{key}_used_bytes')) for key in ('tmp_fs', 'jvm_tmp', 'work'))),
                     mib(get(s, 'derived_metrics', 'wal', 'delta_bytes')), get(s, 'jfr', 'pinned', 'observed_count'),
                     sources(root, d, ['summary.json', 'run/metrics.csv', 'run/heap.csv', 'run/gc.log', 'run/profile.jfr'])])
    return table(['实验', '堆 / 老年代 / RSS 峰值 MiB', 'CPU 均值 / 峰值 %', '分配 MiB/s', '暂停次数 / 总 ms / 占比 %',
                  '暂停 P95 / P99 / Max ms', '/tmp 卷 / JVM 临时 / work 峰值 MiB', 'WAL 增量 MiB', '固定次数', '证据'], rows)


def generate(root):
    root = root.resolve()
    env = environment(root)
    experiments, unfinished = cases(root)
    groups = {group: [run for run in experiments if run[1]['group'] == group] for group in GROUPS}
    lines = ['# Fesod 导入导出系统压力对照', '', '## 实测观察', '', MANUAL_START, manual_text(root), MANUAL_END,
             '', '## 环境与读表口径', '',
             '每个正式条件单独重建 PostgreSQL 数据卷，启动独立 JVM 并保留完整 JFR。每个条件列出一次正式测量。复现步骤见[压测手册](../../../scripts/benchmark/README.md)。', '',
             '单任务行/秒按处理行数除以任务 `durationMs` 计算，导入含逐行拒绝的输入。混合行/秒按所有任务处理行数除以客户端提交至最后终态轮询的墙钟时间计算。附件下载和核验在该窗口之后，A 组下载 TTFB 取 curl 实测的 `time_starttransfer`。', '',
             'GC 停顿来自零阈值 JFR 顶层事件，按开始时间筛选业务窗口。分位数使用最近秩。峰值来自窗口内的实际采样点。C 组 WAL 使用独立数据库的边界快照，其余累计差来自覆盖业务窗口的采样区间。CPU 单核满载为 100%，包括业务线程、JIT 和 GC 线程。`null` 表示缺少可用读数，0 表示观测到零。', '']
    snapshot = next(iter(env['snapshots'].values()), None)
    if snapshot:
        lines += table(['CPU', '可用逻辑核', '内存 GiB', '系统', 'JDK', 'PostgreSQL', 'Fesod', '完整环境与镜像摘要'], [[
            snapshot['cpu_model'], snapshot['available_cpus'], ratio(snapshot['memory_total_bytes'], 2**30), snapshot['os'],
            (snapshot['jdk_build'] or '').split('\n')[0], snapshot['postgres_version'], snapshot['fesod_version'],
            '[env.json](env.json) ' + link(root, root / snapshot['source'], 'environment.txt')]])
    if 'runtime' in env:
        lines += ['', '实测包来自当前源码的 Eclipse 编译结果。归档附有逐类字节匹配结果、编译器版本及参数，复跑可设置 `PERF_BENCHMARK_JAR` 直接使用同一二进制。'
                  f' [实测 JAR]({env["runtime"]["jar"]}) [build-verification.json]({env["runtime"]["build_evidence"]})']
    lines += ['', '## A　导出梯度与下载', '',
              'G1、1 GiB 堆、KEYSET、fetch 2000。审计范围为 2024 全年 UTC，每张表的 500,000 行容量含表头。', '']
    lines += transfer_table(root, 'A', groups['A'])
    if (root / 'preliminary/response-headers').is_dir():
        lines += ['', '首轮十个条件的下载驱动记录了响应头读取完成时刻。上表采用逐条件重跑的首字节计时。首轮原件见 [preliminary/response-headers](preliminary/response-headers/)。']
    lines += ['', '## B　百万行 XLSX 的数据库读取策略', '',
              'Hikari 计时器的累计差覆盖窗口两端的快照，包含此连接池归还的所有连接。MAX 是滚动最大值。数据库事务中空闲连接数来自 `pg_stat_activity`，PG CPU 包含整个数据库容器。', '']
    lines += database_table(root, groups['B'])
    lines += ['', '## C　流式导入、批写策略与同步基线', '',
              '同步逐条请求以 CSV 样本驱动。日期非法或计数为负返回 400，未绑定会员返回 204 并跳过。异步 XLSX 逐批提交，每份错误回执核对工作表序号、原始行号、输入值和原因是否非空。已写入行按会员、日期、计数与采样时刻逐条匹配数据库。', '']
    lines += transfer_table(root, 'C', groups['C'])
    if (root / 'preliminary/sampled-wal').is_dir():
        lines += ['', 'C 的正式试次在提交前、终态后各从 `postgres` 库记录一次实例插入 LSN 和数据库 UTC。表中 WAL 为两次读数的字节差，包含该实例同期产生的 WAL。首轮的秒级采样及回执保存在 [preliminary/sampled-wal](preliminary/sampled-wal/)。']
    lines += ['', '## D　512 MiB 堆下的传统与流式管线', '',
              '传统对照从同一审计投影读取十列，保留全量 List，再构造 POI XSSFWorkbook。工具预留 1 MiB 在 OOM 时记录异常栈和最后完成的行数。', '']
    lines += legacy_table(root, groups['D']) + ['', '### Fesod 异步管线', ''] + transfer_table(root, 'D', groups['D'])
    if (root / 'd-heap.png').is_file():
        lines += ['', '![512 MiB 业务窗口内的逐秒堆观测点](d-heap.png)']
    lines += ['', '## E　四任务混合负载与背压', '',
              '两个 50 万行导出和两个 50 万行导入并发提交。在线负载在预热后按每秒 30 个计划到达时间请求审计分页列表。HTTP 延迟从客户端实际发起到读完响应，计划延迟另含发起前的排队。', '']
    lines += ['后台导入导出使用有界平台线程池。固定事件统计覆盖同一窗口内运行的虚拟线程，完整栈可用于识别触发固定的调用。[TransferLane.java](../../../src/main/java/com/studentunion/shared/transfer/execution/TransferLane.java)', '']
    lines += online_tables(root, groups['E'])
    lines += ['', '## F　四种 JDK 25 GC', '', '### F1　1 GiB 堆的批处理吞吐', '',
              '四组均使用 KEYSET、PG_UNNEST，fetch 和 batch 都为 2000。先比较同一 JVM 连续完成百万行导出和五十万行导入的完整时间。下方另列独立新 JVM 的单方向试次。', '']
    pairs = []
    for d, c, s in groups['F1']:
        if not c.get('sequential'):
            continue
        w = window(d, s)
        pairs.append([c['gc'], ratio(get(s, 'jobs', 'export', 'durationMs'), 1000),
                      ratio(get(s, 'jobs', 'import', 'durationMs'), 1000), elapsed(w['start'], w['end']), window_rate(d, c, s),
                      delta(s, 'process_cpu_seconds_total'), mib(metric(s, 'process_rss_bytes')),
                      get(s, 'gc', 'observed_pause_count'), separate(get(s, 'gc', 'pause_ms', 'p99'), get(s, 'gc', 'pause_ms', 'max')),
                      get(s, 'gc', 'pause_pct'), sources(root, d, ['window.json', 'jobs/export.json', 'jobs/import.json', 'summary.json'])])
    lines += table(['GC', '导出任务秒', '导入任务秒', '合计墙钟秒', '合计行/秒', '进程 CPU 秒', 'RSS 峰值 MiB', '暂停次数',
                    'P99 / Max ms', '暂停占比 %', '证据'], pairs) + ['']
    for kind in ('export', 'import'):
        single = [run for run in groups['F1'] if len(run[1]['jobs']) == 1 and run[1]['jobs'][0]['kind'] == kind]
        lines += transfer_table(root, 'F', single) + ['']
    lines += ['### F2　512 MiB 堆的百万行 XLSX 导出', ''] + transfer_table(root, 'F', groups['F2']) + ['']
    incidents = []
    for d, c, s in groups['F2']:
        incidents.append([c['gc'], get(s, 'gc', 'allocation_stall', 'observed_count') if c['gc'] == 'ZGC' else '—',
                          get(s, 'gc', 'allocation_stall', 'observed_duration_ms') if c['gc'] == 'ZGC' else '—',
                          *(get(s, 'gc', 'incidents', key) for key in ('full', 'evacuation_allocation_failure', 'degenerated')),
                          sources(root, d, ['gc-window.log', 'jfr-print.json', 'summary.json'])])
    lines += table(['GC', 'ZAllocationStall 次数', 'Stall 总 ms', 'Full GC', '疏散分配失败（含 To-space exhausted）', 'Degenerated', '证据'], incidents)
    lines += ['', '### F3　1 GiB 堆的双百万行导出与在线尾延迟', '', '导出并发槽为 2。每个 GC 在相同在线目标速率下同时提交两个百万行 XLSX 导出。', '']
    lines += online_tables(root, groups['F3'])
    if (root / 'f3-throughput-latency.png').is_file():
        lines += ['', '![批处理吞吐和在线审计列表 P99 的四个实测点](f3-throughput-latency.png)']
    lines += ['', '## 各条件的资源与停顿明细', '',
              '`/tmp` 整卷包含同机进程和核验器临时 SQLite 的占用。JVM 私有临时目录与传输 `work` 分列。RSS 为 Linux 进程驻留内存，包含堆外页。传统工具的堆采样来自同版本 JDK 的 `jstat`。', '']
    lines += resources(root, experiments)
    warnings = [[name(d, c), warning, link(root, d / 'summary.json')] for d, c, s in experiments for warning in s.get('warnings', [])]
    if warnings:
        lines += ['', '## 采集覆盖说明', ''] + table(['条件', '采集器记录', '来源'], warnings)
    if unfinished:
        lines += ['', '## 未完成的试次', ''] + table(['目录', '缺少的终态证据', '现场'], unfinished)
    (root / 'env.json').write_text(json.dumps(env, ensure_ascii=False, indent=2, allow_nan=False) + '\n')
    (root / 'SUMMARY.md').write_text('\n'.join(lines) + '\n')


def self_test():
    assert fmt(0) == '0' and fmt(None) == 'null' and ratio(0, 1) == 0 and ratio(1, 0) is None
    assert elapsed('2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z') == 0
    assert metric({'metrics': {'fields': {'x': {'max': 0}}}}, 'x') == 0
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        directory = root / 'raw' / 'arbitrary'
        directory.mkdir(parents=True)
        (directory / 'case.json').write_text(json.dumps({'id': '任意', 'group': 'A', 'jobs': [
            {'label': 'export', 'kind': 'export', 'rows': 1, 'format': 'CSV'}]}))
        (directory / 'summary.json').write_text(json.dumps({'jobs': {'export': {'status': 'SUCCEEDED'}}}))
        (directory / 'verification.json').write_text('{}')
        (directory / 'window.json').write_text('{}')
        pending = root / 'raw' / 'd-incomplete'
        pending.mkdir()
        (pending / 'case.json').write_text(json.dumps({'id': '未结束', 'group': 'D', 'jobs': [{'kind': 'legacy'}]}))
        failed = root / 'raw' / 'attempt-failed'
        failed.mkdir()
        (failed / 'case.json').write_text(json.dumps({'id': '排除', 'group': 'A', 'jobs': []}))
        generate(root)
        report = (root / 'SUMMARY.md').read_text()
        assert '任意' in report and '排除' not in report and '[summary.json]' in report
        assert 'd-incomplete' in report and '## 未完成的试次' in report
        (root / 'SUMMARY.md').write_text(report.replace(MANUAL_START, MANUAL_START + '\n观察样例'))
        generate(root)
        assert '观察样例' in (root / 'SUMMARY.md').read_text()


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, nargs='?', help='含 raw/ 的归档根目录')
    parser.add_argument('--self-test', action='store_true')
    args = parser.parse_args()
    if args.self_test:
        self_test()
    elif args.archive:
        generate(args.archive)
    else:
        parser.error('请指定归档根目录或 --self-test')
