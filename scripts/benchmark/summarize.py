#!/usr/bin/env python3
"""汇总单次实验；所有窗口使用 UTC，分位数使用最近秩观测值。"""
import argparse
import csv
from datetime import datetime, timedelta, timezone
from decimal import Decimal
import json
import math
from pathlib import Path
import re
import subprocess
import tempfile


def timestamp(value):
    normalized = re.sub(r'(?<=\d{2}:\d{2}:\d{2})\.(\d+)', lambda m: '.' + m[1][:6].ljust(6, '0'), value)
    normalized = re.sub(r'Z$', '+00:00', normalized)
    normalized = re.sub(r'([+-]\d{2})(\d{2})$', r'\1:\2', normalized)
    result = datetime.fromisoformat(normalized)
    if result.tzinfo is None:
        raise ValueError(f"时间缺少时区: {value}")
    return result.astimezone(timezone.utc)


def duration_ms(value):
    # JFR JSON 的 duration 是 ISO-8601 时间长度。
    match = re.fullmatch(r"PT(?:(\d+(?:\.\d+)?)H)?(?:(\d+(?:\.\d+)?)M)?(?:(\d+(?:\.\d+)?)S)?", value)
    if not match or not any(match.groups()):
        raise ValueError(f"不支持的 JFR duration: {value}")
    h, m, s = (Decimal(part or '0') for part in match.groups())
    return (h * 3600 + m * 60 + s) * 1000


def distribution(values, source):
    values = sorted(values)
    if not values:
        return {"source": source, "samples": 0, "min": None, "max": None, "p50": None, "p95": None, "p99": None}
    return {"source": source, "samples": len(values), "min": float(values[0]), "max": float(values[-1]),
            **{f"p{p}": float(values[math.ceil(len(values) * p / 100) - 1]) for p in (50, 95, 99)}}


def event_window(event, start, end):
    return start <= timestamp(event['values']['startTime']) <= end


def read_samples(path, start, end, warnings, online=False):
    if not path.exists() or not path.stat().st_size:
        warnings.append(f"{path.name}: 无采样文件或文件为空")
        return {"source": str(path), "samples": 0, "fields": {}}
    with path.open(newline='') as stream:
        reader = csv.DictReader(stream)
        time_field = next((key for key in ('utc', 'timestamp', 'time') if key in (reader.fieldnames or [])), None)
        if time_field is None:
            warnings.append(f"{path.name}: 缺少 utc/timestamp/time，无法按窗口筛选")
            return {"source": str(path), "samples": 0, "fields": {}}
        if online and 'phase' not in (reader.fieldnames or []):
            warnings.append(f"{path.name}: 缺少 phase，不能按计划到达时间筛选")
            return {"source": str(path), "samples": 0, "fields": {}, "scope": "phase 缺失"}
        all_rows = sorted(((timestamp(row[time_field]), row) for row in reader), key=lambda item: item[0])
        rows = [row for time, row in all_rows if row.get('phase') == 'window'] if online else [row for time, row in all_rows if start <= time <= end]
    fields = {}
    for name in reader.fieldnames or []:
        if name == time_field:
            continue
        values = []
        for row in rows:
            try:
                value = Decimal(row[name])
                if value.is_finite():
                    values.append(value)
            except (ValueError, TypeError, ArithmeticError):
                pass
        if values:
            fields[name] = distribution(values, str(path))
            fields[name]['missing_samples'] = len(rows) - len(values)
    if not rows:
        warnings.append(f"{path.name}: 业务窗口内没有采样；不能视为零")
    if online:
        return {"source": str(path), "samples": len(rows), "fields": fields, "scope": "计划到达时间属于业务窗口，包含窗口后才开始的排队请求"}
    # 每行从 utc 开始采集；下一行的开始时间证明上一行已经完成。
    before = None
    for index, item in enumerate(all_rows):
        if index == 0 and item[0] <= start:
            before = item  # 矩阵在放行业务前等待首行写入并 flush。
        elif index and item[0] + timedelta(milliseconds=1) <= start:
            before = all_rows[index - 1]
    after = next(((time, row) for time, row in all_rows if time >= end), None)
    bracket = None
    if before and after:
        counters = {}
        for name in reader.fieldnames or []:
            if not (name.endswith('_total') or name in ('hikari_usage_count', 'hikari_usage_total_seconds', 'wal_bytes_since_start', 'pg_xact_commit', 'pg_xact_rollback', 'pg_temp_files', 'pg_temp_bytes')):
                continue
            try:
                first, last = Decimal(before[1][name]), Decimal(after[1][name])
                if first.is_finite() and last.is_finite() and last >= first:
                    difference = last - first
                    counters[name] = {'start': float(first), 'end': float(last),
                                      'delta': int(difference) if difference == difference.to_integral_value() else float(difference)}
            except (ValueError, TypeError, ArithmeticError):
                pass
        bracket = {'start': before[0].isoformat(), 'end': after[0].isoformat(), 'counters': counters,
                   'scope': '左行在窗口前完成（首行由放行前 flush 保证），右行在窗口结束后开始。'
                            '计数差含窗口外时间。速率分母使用两行实测 UTC 之差，各列在行内顺序采集。'}
    else:
        warnings.append(f"{path.name}: 缺少窗口前后包围采样，累计计数差不可用")
    return {"source": str(path), "samples": len(rows), "fields": fields, 'bracket': bracket}


def read_heap(path, start, end):
    if not path.exists() or not path.stat().st_size:
        return None
    with path.open(newline='') as stream:
        rows = list(csv.DictReader(stream))
    time_field = next((key for key in ('utc', 'timestamp', 'time') if rows and key in rows[0]), None)
    if time_field:
        rows = [row for row in rows if start <= timestamp(row[time_field]) <= end]
    values = []
    for row in rows:
        try:
            value = Decimal(row['heap_used_bytes'])
            if value.is_finite():
                values.append(value)
        except (KeyError, ValueError, TypeError, ArithmeticError):
            pass
    return {'source': str(path), 'samples': len(rows), 'heap_used_bytes': distribution(values, str(path)),
            'scope': '业务窗口' if time_field else '整个采样过程；缺少 UTC，无法筛选业务窗口',
            'window_filtered': bool(time_field)}


GC_LINE = re.compile(r'^\[(?P<time>[^]]+)\].*?\[(?P<tags>gc(?:,[^]]*)?\s*)\]\s*(?P<message>.*)$')
GC_DURATION = re.compile(r'(?P<duration>\d+(?:\.\d+)?)\s*(?P<unit>ms|s)\s*$')


def classify_gc(message, tags):
    lower = message.lower()
    if 'allocation stall' in lower and 'allocation stalls:' not in lower:
        return 'allocation_stall'
    if ('to-space exhausted' in lower or 'to space exhausted' in lower) and not ('pause' in lower and GC_DURATION.search(message)):
        return 'to_space_exhausted'
    if 'degenerated' in lower:
        return 'degenerated'
    if 'pause full' in lower or 'full gc' in lower:
        return 'full'
    if 'pause' in lower:
        return 'pause' if tags in ('gc', 'gc,phases') and GC_DURATION.search(message) else 'subphase'
    if 'concurrent' in lower:
        return 'concurrent'
    return 'subphase' if 'phases' in tags else 'other'


def gc_log(path, output, start, end, warnings):
    categories = {key: 0 for key in ('pause', 'subphase', 'concurrent', 'allocation_stall', 'full', 'degenerated', 'to_space_exhausted', 'other')}
    pauses = []
    incidents = {name: set() for name in ('full', 'degenerated', 'to_space_exhausted', 'evacuation_allocation_failure')}
    lines = []
    if not path.exists():
        warnings.append('gc.log 缺失')
        output.write_text('')
        return categories, pauses, False, incidents
    for line in path.read_text(errors='replace').splitlines():
        match = GC_LINE.match(line)
        if not match:
            continue
        try:
            when = timestamp(match['time'])
        except ValueError:
            continue
        if not start <= when <= end:
            continue
        lines.append(line)
        tags = match['tags'].strip()
        category = classify_gc(match['message'], tags)
        categories[category] += 1
        gc_id = re.search(r'\bGC\((\d+)\)', match['message'])
        lower = match['message'].lower()
        if gc_id and ('to-space exhausted' in lower or 'to space exhausted' in lower or
                      re.search(r'evacuation failure:\s*allocation\b', lower)):
            incidents['evacuation_allocation_failure'].add(gc_id.group(1))
        if gc_id and ('to-space exhausted' in lower or 'to space exhausted' in lower):
            incidents['to_space_exhausted'].add(gc_id.group(1))
        if gc_id and category in incidents:
            incidents[category].add(gc_id.group(1))
        # Full/Degenerated 顶层结束行也可能是一次停顿，不能把其子阶段计入。
        duration = GC_DURATION.search(match['message'])
        if duration and tags in ('gc', 'gc,phases') and (category == 'pause' or
                (category in ('full', 'degenerated') and 'pause' in match['message'].lower())):
            value = Decimal(duration['duration']) * (1000 if duration['unit'] == 's' else 1)
            pauses.append((when, value, gc_id.group(1) if gc_id else None))
    output.write_text('\n'.join(lines) + ('\n' if lines else ''))
    return categories, pauses, True, incidents


def stack_key(values):
    stack = values.get('stackTrace') or {}
    frames = stack.get('frames') or []
    if not frames:
        return None
    method = frames[0].get('method') or {}
    owner = (method.get('type') or {}).get('name', '?').replace('/', '.')
    return owner + '.' + method.get('name', '?')


def enabled_for_window(events, event_id, start, end, bounds):
    if not event_id or not bounds or bounds[0] > start or bounds[1] < end:
        return False
    settings = [e['values'] for e in events if e['type'] == 'jdk.ActiveSetting'
                and str(e['values']['id']) == event_id and timestamp(e['values']['startTime']) <= end]
    selected = {}
    for item in sorted(settings, key=lambda value: timestamp(value['startTime'])):
        if timestamp(item['startTime']) > start and selected.get(item['name']) != item['value']:
            return False
        selected[item['name']] = item['value']
    return selected.get('enabled') == 'true' and bool(re.fullmatch(r'0(?:\.0+)?\s*(?:ns|us|µs|ms|s)', selected.get('threshold', '')))


def derived_metrics(metrics):
    fields = metrics['fields']
    bracket = metrics.get('bracket')
    result = {'process_cpu_pct_peak': fields.get('process_cpu_pct', {}).get('max'),
              'process_cpu_pct_mean': None, 'pg_container_cpu_pct_mean': None,
              'allocated_bytes_per_second': None, 'scope': None}
    if bracket:
        seconds = (timestamp(bracket['end']) - timestamp(bracket['start'])).total_seconds()
        if seconds > 0:
            counters = bracket['counters']
            for key, field, scale in (('process_cpu_pct_mean', 'process_cpu_seconds_total', 100),
                                      ('pg_container_cpu_pct_mean', 'pg_container_cpu_seconds_total', 100),
                                      ('allocated_bytes_per_second', 'jvm_allocated_bytes_total', 1)):
                if field in counters:
                    result[key] = counters[field]['delta'] / seconds * scale
            count = counters.get('hikari_usage_count', {}).get('delta')
            total = counters.get('hikari_usage_total_seconds', {}).get('delta')
            result['hikari_usage'] = {'count': count, 'total_seconds': total,
                                      'mean_seconds': total / count if count and total is not None else None,
                                      'scope': bracket['scope'], 'source': metrics['source']}
            result['scope'] = bracket['scope']
            result['start'], result['end'] = bracket['start'], bracket['end']
    result['source'] = metrics['source']
    return result


def wal_metrics(case_dir, metrics, start, end, warnings):
    paths = [case_dir / 'wal-before.json', case_dir / 'wal-after.json']
    if any(path.exists() for path in paths):
        try:
            before, after = [json.loads(path.read_text()) for path in paths]
            left, right = timestamp(before['utc']), timestamp(after['utc'])
            first, last = int(before['position_bytes']), int(after['position_bytes'])
            if not (left <= start <= end <= right and 0 <= first <= last and before['lsn'] and after['lsn']):
                raise ValueError('快照未包围窗口或 WAL 回退')
            return {'delta_bytes': last - first, 'start': before['utc'], 'end': after['utc'],
                    'start_lsn': before['lsn'], 'end_lsn': after['lsn'],
                    'before_source': str(paths[0]), 'after_source': str(paths[1]), 'scope': '独立 WAL 快照包围业务窗口，包含窗口外时间'}
        except (OSError, ValueError, TypeError, KeyError, json.JSONDecodeError) as error:
            warnings.append(f'WAL 快照不可用: {error}；尝试采样包围值')
    bracket = metrics.get('bracket') or {}
    counter = bracket.get('counters', {}).get('wal_bytes_since_start')
    return {'delta_bytes': counter['delta'] if counter else None,
            'start': bracket.get('start'), 'end': bracket.get('end'),
            'source': metrics.get('source'), 'scope': bracket.get('scope', '缺少可信的窗口包围采样')}


def load_jobs(case_dir, case, warnings):
    configured = case.get('jobs') or []
    if configured and all(isinstance(job, dict) and job.get('kind') == 'legacy' for job in configured):
        return {}  # 此对照的终态在 run/exit-code.txt 与 stderr.log 中。
    labels = [job['label'] for job in configured if isinstance(job, dict) and 'label' in job]
    if labels:
        paths = [case_dir / 'jobs' / (label + '.json') for label in labels
                 if isinstance(label, str) and Path(label).name == label]
    else:
        paths = sorted((case_dir / 'jobs').glob('*.json'))
    jobs = {}
    for path in paths:
        if not path.is_file():
            warnings.append(f"任务终态缺失: jobs/{path.name}")
            continue
        value = json.loads(path.read_text())
        if isinstance(value, dict) and 'status' in value and 'processedRows' in value:
            jobs[path.stem] = value
        elif labels:
            warnings.append(f"任务终态格式无效: jobs/{path.name}")
    return jobs


def relative_sources(value, case_dir):
    if isinstance(value, dict):
        for key, item in value.items():
            if key.endswith('source') and isinstance(item, str):
                prefix = str(case_dir).rstrip('/') + '/'
                if item.startswith(prefix):
                    value[key] = item[len(prefix):]
                elif item.startswith('profile.jfr:'):
                    value[key] = 'run/' + item
            else:
                relative_sources(item, case_dir)
    elif isinstance(value, list):
        for item in value:
            relative_sources(item, case_dir)


def summarize_jobs(jobs, window_ms):
    details = {}
    for label, job in jobs.items():
        duration = job.get('durationMs')
        rows = job.get('processedRows')
        details[label] = {'duration_ms': duration, 'processed_rows': rows,
                          'rows_per_second': rows * 1000 / duration if isinstance(rows, (int, float)) and isinstance(duration, (int, float)) and duration > 0 else None,
                          'source': f'jobs/{label}.json'}
    rows = [item['processed_rows'] for item in details.values()]
    return {'jobs': details, 'window_duration_ms': float(window_ms),
            'total_processed_rows': sum(rows) if rows and all(isinstance(n, (int, float)) for n in rows) else None,
            'window_rows_per_second': float(sum(rows) * 1000 / window_ms) if window_ms and rows and all(isinstance(n, (int, float)) for n in rows) else None,
            'scope': '业务窗口墙钟时间；混合场景计所有任务处理行数',
            'unavailable_reason': None if jobs else '无任务终态文件或该实验不生成任务终态'}


def summarize(case_dir):
    case = json.loads((case_dir / 'case.json').read_text())
    window = json.loads((case_dir / 'window.json').read_text())
    start, end = timestamp(window['start']), timestamp(window['end'])
    if end < start:
        raise ValueError('window.end 早于 window.start')
    warnings = []
    run = case_dir / 'run'
    run_info = json.loads((run / 'run.json').read_text()) if (run / 'run.json').exists() else {}
    collector = str(run_info.get('gc', '')).lower()
    stall_applicable = ('z' in collector) if collector else None
    heap = read_heap(run / 'heap.csv', start, end)
    if heap is not None and not (run / 'metrics.csv').exists():
        metrics = {'source': None, 'samples': 0, 'fields': {}, 'bracket': None, 'unavailable_reason': '传统基线不采集 HTTP 指标'}
    else:
        metrics = read_samples(run / 'metrics.csv', start, end, warnings)
    online_path = case_dir / 'online.csv'
    online = read_samples(online_path, start, end, warnings, online=True) if online_path.exists() and case.get('rps', 0) > 0 else None
    categories, log_pauses, log_present, incidents = gc_log(run / 'gc.log', case_dir / 'gc-window.log', start, end, warnings)
    events = []
    jfr_path = run / 'profile.jfr'
    jfr_ok = False
    bounds = None
    ids = {}
    if jfr_path.is_file() and jfr_path.stat().st_size:
        summary = subprocess.run(['jfr', 'summary', str(jfr_path)], check=True, capture_output=True, text=True)
        (case_dir / 'jfr-summary.txt').write_text(summary.stdout)
        printed = subprocess.run(['jfr', 'print', '--json', '--stack-depth', '1', '--events',
                                  'jdk.GCPhasePause,jdk.GarbageCollection,jdk.VirtualThreadPinned,jdk.ZAllocationStall,jdk.DataLoss', str(jfr_path)],
                                 check=True, capture_output=True, text=True)
        (case_dir / 'jfr-print.json').write_text(printed.stdout)
        events = json.loads(printed.stdout)['recording']['events']
        metadata = subprocess.run(['java', str(Path(__file__).with_name('JfrBounds.java')), str(jfr_path)],
                                  check=True, capture_output=True, text=True)
        (case_dir / 'jfr-settings.tsv').write_text(metadata.stdout)
        for line in metadata.stdout.splitlines():
            parts = line.split('\t')
            if parts[0] == 'type':
                ids[parts[2]] = parts[1]
            elif parts[0] == 'bounds':
                bounds = (timestamp(parts[1]), timestamp(parts[2]))
            elif parts[0] == 'setting':
                events.append({'type': 'jdk.ActiveSetting', 'values': {'id': parts[1], 'startTime': parts[2], 'name': parts[3], 'value': parts[4]}})
        if case.get('mixed') or case.get('mode') == 'mixed' or case.get('kind') == 'mixed' or len(case.get('jobs', [])) > 1 or case.get('rps', 0) > 0:
            pinned_print = subprocess.run(['jfr', 'print', '--events', 'jdk.VirtualThreadPinned', '--stack-depth', '64', str(jfr_path)], check=True, capture_output=True, text=True)
            (case_dir / 'jfr-pinned.txt').write_text(pinned_print.stdout)
        jfr_ok = True
    else:
        warnings.append('profile.jfr 缺失或为空；JFR 指标不可用')
    phases = [event for event in events if event['type'] == 'jdk.GCPhasePause' and event_window(event, start, end)]
    pins = [event for event in events if event['type'] == 'jdk.VirtualThreadPinned' and event_window(event, start, end)]
    stalls = [event for event in events if event['type'] == 'jdk.ZAllocationStall' and event_window(event, start, end)]
    losses = [event for event in events if event['type'] == 'jdk.DataLoss' and
              timestamp(event['values']['startTime']) <= end and
              timestamp(event['values']['startTime']) + timedelta(microseconds=int(duration_ms(event['values'].get('duration', 'PT0S')) * 1000)) >= start]
    # 日志按完成时间记录，JFR 按开始时间记录；只用相互吻合的顶层停顿验证覆盖。
    unmatched = list(phases)
    matched = 0
    missing_interior = 0
    for when, length, gc_id in log_pauses:
        for event in unmatched:
            values = event['values']
            phase_length = duration_ms(values['duration'])
            phase_end = timestamp(values['startTime']) + timedelta(microseconds=float(phase_length * 1000))
            if abs((phase_end - when).total_seconds()) <= .005 and ((gc_id is not None and str(values.get('gcId')) == gc_id) or (gc_id is None and abs(phase_length - length) <= Decimal('0.005'))):
                unmatched.remove(event)
                matched += 1
                break
        else:
            pause_start = when - timedelta(microseconds=int(length * 1000))
            if pause_start > start + timedelta(milliseconds=5) and when < end - timedelta(milliseconds=5):
                missing_interior += 1
    phase_enabled = enabled_for_window(events, ids.get('jdk.GCPhasePause'), start, end, bounds)
    pin_enabled = enabled_for_window(events, ids.get('jdk.VirtualThreadPinned'), start, end, bounds)
    stall_enabled = enabled_for_window(events, ids.get('jdk.ZAllocationStall'), start, end, bounds)
    coverage = phase_enabled and not missing_interior and not losses
    pin_enabled = pin_enabled and not losses
    stall_enabled = stall_enabled and not losses
    crosscheck = log_present and matched == len(log_pauses) and not unmatched
    if losses:
        warnings.append('业务窗口内出现 JFR DataLoss；JFR 事件覆盖及零事件结论不完整')
    if missing_interior:
        warnings.append('窗口内部存在未匹配的顶层 GC 日志停顿；JFR 停顿覆盖不足')
    if not coverage:
        warnings.append('GCPhasePause 启用、零阈值或录制时间覆盖未确认；停顿分位数仅作观测')
    if log_present and not crosscheck:
        warnings.append('GC 日志与 JFR 停顿未全部匹配；请检查业务窗口边界和采集器日志格式')
    if not pin_enabled:
        warnings.append('VirtualThreadPinned 启用、零阈值或录制时间覆盖未确认；次数仅作观测')
    hotspots = {}
    for event in pins:
        key = stack_key(event['values']) or '(无堆栈)'
        item = hotspots.setdefault(key, {'count': 0, 'duration_ms': Decimal(0)})
        item['count'] += 1
        item['duration_ms'] += duration_ms(event['values']['duration'])
    hotlist = [{'frame': k, 'count': v['count'], 'duration_ms': float(v['duration_ms'])}
               for k, v in sorted(hotspots.items(), key=lambda item: (-item[1]['duration_ms'], item[0]))]
    jobs = load_jobs(case_dir, case, warnings)
    pause_sum = sum((duration_ms(e['values']['duration']) for e in phases), Decimal(0))
    pin_sum = sum((duration_ms(e['values']['duration']) for e in pins), Decimal(0))
    window_ms = Decimal(str((end - start).total_seconds())) * 1000
    result = {
        'case': case, 'window': window,
        'metrics': metrics, 'heap': heap, 'derived_metrics': {**derived_metrics(metrics), 'wal': wal_metrics(case_dir, metrics, start, end, warnings)}, 'online': online, 'jobs': jobs,
        'job_metrics': summarize_jobs(jobs, window_ms),
        'gc': {'log_source': str(run / 'gc.log'), 'log_present': log_present, 'log_line_categories': categories if log_present else None,
               'incidents': {name: len(values) if log_present else None for name, values in incidents.items()},
               'allocation_stall': {'source': 'profile.jfr:jdk.ZAllocationStall', 'applicable': stall_applicable, 'coverage_confirmed': stall_enabled and stall_applicable is not False,
                                    'observed_count': len(stalls) if stalls or (stall_enabled and stall_applicable) else None,
                                    'observed_duration_ms': float(sum((duration_ms(e['values']['duration']) for e in stalls), Decimal(0))) if stalls or (stall_enabled and stall_applicable) else None},
               'log_top_level_pause_count': len(log_pauses) if log_present else None,
               'log_pause_crosscheck': crosscheck if log_present else None,
               'unmatched_interior_log_pauses': missing_interior if log_present else None,
               'jfr_pause_coverage_confirmed': coverage, 'matched_log_pauses': matched,
               'observed_pause_count': len(phases) if phases or coverage else None,
               'observed_pause_total_ms': float(pause_sum) if phases or coverage else None,
               'pause_pct': float(pause_sum / window_ms * 100) if coverage and window_ms else None,
               'pause_scope': '按事件开始时间筛选；完整事件时长除以窗口长度',
               'pause_ms': distribution([duration_ms(e['values']['duration']) for e in phases], 'profile.jfr:jdk.GCPhasePause')},
        'jfr': {'available': jfr_ok, 'summary_scope': 'entire recording', 'print_scope': 'entire recording; selected event types',
                'data_loss': {'source': 'profile.jfr:jdk.DataLoss', 'observed_count': len(losses) if jfr_ok else None,
                              'events': [event['values'] for event in losses]},
                'observed_event_bounds': [value.isoformat() for value in bounds] if bounds else None,
                'pinned': {'source': 'profile.jfr:jdk.VirtualThreadPinned', 'coverage_confirmed': pin_enabled,
                           'observed_count': len(pins) if pins or pin_enabled else None,
                           'observed_duration_ms': float(pin_sum) if pins or pin_enabled else None,
                           'duration_ms': distribution([duration_ms(e['values']['duration']) for e in pins], 'profile.jfr:jdk.VirtualThreadPinned'),
                           'hotspots': hotlist}},
        'warnings': warnings,
    }
    for key, value in result.items():
        if key not in ('case', 'window', 'jobs'):
            relative_sources(value, case_dir)
    with tempfile.NamedTemporaryFile(mode='w', encoding='utf-8', dir=case_dir, prefix='.summary-', delete=False) as stream:
        temporary = Path(stream.name)
        try:
            stream.write(json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False) + '\n')
            stream.close()
            temporary.replace(case_dir / 'summary.json')
        finally:
            temporary.unlink(missing_ok=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('case_dir', type=Path)
    summarize(parser.parse_args().case_dir)
