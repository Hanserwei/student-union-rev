#!/usr/bin/env python3
"""通过真实管理 API 执行单个隔离实验；下载和逐行核验不计入窗口。"""
import concurrent.futures
import csv
from datetime import datetime, timezone
import hashlib
import http.client
import json
import os
from pathlib import Path
import re
import sqlite3
import subprocess
import sys
import tempfile
import threading
import time
from urllib.parse import quote, urlencode
from xml.etree import ElementTree as ET
from xml.parsers import expat
from zipfile import ZipFile

NS = '{http://schemas.openxmlformats.org/spreadsheetml/2006/main}'
HEAD = ['telegramUserId', 'statDate', 'messageCount', 'sampledAt']
ROOT = '/api/v1/admin/data-transfer/jobs'
TERMINAL = {'SUCCEEDED', 'FAILED', 'CANCELLED'}


def utc():
    return datetime.now(timezone.utc).isoformat().replace('+00:00', 'Z')


def dump(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def require(condition, message):
    if not condition:
        raise ValueError(message)


def checksum(path):
    h = hashlib.sha256()
    with path.open('rb') as f:
        for block in iter(lambda: f.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


class Client:
    def __init__(self, port, cookies=None):
        self.port, self.cookies = port, dict(cookies or {})

    def request(self, method, path, body=None, headers=None, upload=None):
        conn = http.client.HTTPConnection('127.0.0.1', self.port, timeout=300)
        headers = dict(headers or {})
        if self.cookies:
            headers['Cookie'] = '; '.join(k + '=' + v for k, v in self.cookies.items())
        if method in ('POST', 'PUT'):
            headers['X-XSRF-TOKEN'] = self.cookies.get('XSRF-TOKEN', '')
        started = time.monotonic()
        try:
            if upload:
                boundary = 'benchmark-9527fce826ea4a23'
                prefix = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="sample{upload.suffix}"\r\n'
                          'Content-Type: application/octet-stream\r\n\r\n').encode()
                suffix = f'\r\n--{boundary}--\r\n'.encode()
                headers.update({'Content-Type': 'multipart/form-data; boundary=' + boundary,
                                'Content-Length': str(len(prefix) + upload.stat().st_size + len(suffix))})
                conn.putrequest(method, path)
                for k, v in headers.items():
                    conn.putheader(k, v)
                conn.endheaders()
                conn.send(prefix)
                with upload.open('rb') as f:
                    for block in iter(lambda: f.read(1024 * 1024), b''):
                        conn.send(block)
                conn.send(suffix)
            else:
                conn.request(method, path, body=body, headers=headers)
            response = conn.getresponse()
            ttfb = time.monotonic() - started
            for name, value in response.getheaders():
                if name.lower() == 'set-cookie':
                    key, val = value.split(';', 1)[0].split('=', 1)
                    if val:
                        self.cookies[key] = val
                    else:
                        self.cookies.pop(key, None)
            return response.status, response.read(), ttfb
        finally:
            conn.close()

    def json(self, method, path, value=None, upload=None):
        body = None if value is None else json.dumps(value).encode()
        headers = {} if body is None else {'Content-Type': 'application/json'}
        status, data, _ = self.request(method, path, body, headers, upload=upload)
        if not 200 <= status < 300:
            raise RuntimeError(f'{method} {path}: HTTP {status}: {data[:1000].decode(errors="replace")}')
        return json.loads(data) if data else None


def workbook_rows(path):
    with ZipFile(path) as z:
        shared = []
        if 'xl/sharedStrings.xml' in z.namelist():
            with z.open('xl/sharedStrings.xml') as f:
                for _, el in ET.iterparse(f, events=('end',)):
                    if el.tag == NS + 'si':
                        shared.append(''.join(el.itertext()))
                        el.clear()
        sheets = sorted((n for n in z.namelist() if re.fullmatch(r'xl/worksheets/sheet\d+\.xml', n)),
                        key=lambda n: int(re.search(r'(\d+)\.xml$', n).group(1)))
        require(sheets, f'{path}: 缺少工作表')
        for sheet_no, name in enumerate(sheets, 1):
            with z.open(name) as f:
                for _, row in ET.iterparse(f, events=('end',)):
                    if row.tag != NS + 'row':
                        continue
                    cells = []
                    for cell in row:
                        require(cell.find(NS + 'f') is None, f'{path}: 含公式')
                        ref = cell.get('r', '')
                        letters = re.match(r'[A-Z]+', ref)
                        require(letters is not None, f'{path}: 单元格地址缺失')
                        index = 0
                        for ch in letters.group():
                            index = index * 26 + ord(ch) - 64
                        while len(cells) < index:
                            cells.append('')
                        text = ''.join(cell.itertext()) if cell.get('t') == 'inlineStr' else (cell.findtext(NS + 'v') or '')
                        cells[index - 1] = shared[int(text)] if cell.get('t') == 's' else text
                    yield sheet_no, int(row.get('r')), cells
                    row.clear()


def input_rows(path):
    if path.suffix.lower() == '.csv':
        with path.open(encoding='utf-8-sig', newline='') as f:
            for number, row in enumerate(csv.reader(f), 1):
                yield 1, number, row
    elif path.suffix.lower() == '.xlsx':
        yield from workbook_rows(path)
    else:
        raise ValueError(f'不支持的样本: {path}')


def sql_stream(query, database='student_union_perf'):
    env = {key: value for key, value in os.environ.items() if not key.startswith('PG')}
    env.update(PGPASSWORD=os.environ['PERF_DB_PASSWORD'], PGCONNECT_TIMEOUT='5')
    return subprocess.Popen(['psql', '-X', '-w', '-qAt', '-v', 'ON_ERROR_STOP=1', '-h', '127.0.0.1',
                             '-p', os.environ['PERF_DB_PORT'], '-U', 'student_union_perf', '-d', database,
                             '-c', query], stdout=subprocess.PIPE, text=True, env=env)


def db_scalar(query):
    p = sql_stream(query)
    result = p.stdout.read().strip()
    require(p.wait() == 0, '数据库查询失败')
    return result


def capture_wal(path, moment):
    query = """WITH reading AS MATERIALIZED (
        SELECT current_setting('student_union.benchmark', true) AS marker,
               pg_current_wal_insert_lsn() AS lsn, clock_timestamp() AS captured_at
    ) SELECT row_to_json(r) FROM (
        SELECT marker, lsn::text AS lsn, pg_wal_lsn_diff(lsn, '0/0')::bigint AS position_bytes,
               to_char(captured_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS utc
        FROM reading
    ) r"""
    process = sql_stream(query, 'postgres')
    output = process.stdout.read().strip()
    require(process.wait() == 0, 'WAL 查询失败')
    reading = json.loads(output)
    require(reading['marker'] == 'transfer-v1', '数据库不是已标记的专用压测实例')
    reading.update(instance='dedicated benchmark PostgreSQL', capture_moment=moment)
    dump(path, reading)


def prepare(job, db, members):
    path = Path(job['sample']).resolve(strict=True)
    require(path.suffix.lower() in ('.csv', '.xlsx'), '样本格式必须为 CSV 或 XLSX')
    if job['kind'] == 'sync':
        require(path.suffix.lower() == '.csv', '同步样本必须为 CSV')
    count = dirty = bad_http = 0
    for sheet, number, cells in input_rows(path):
        if number == 1:
            require(cells == HEAD, f'{path}: 表头错误')
            continue
        require(len(cells) == 4, f'{path}:{number}: 列数错误')
        count += 1
        telegram, date, value, at = cells
        invalid = date == 'invalid-date' or value == '-1' or int(telegram) > 7_000_000_000 + members
        if invalid:
            bad_http += date == 'invalid-date' or value == '-1'
            dirty += 1
            db.execute('insert into errors values (?,?,?,?,?,?,?)', (job['label'], sheet, number, *cells))
        else:
            # 实验样本须为唯一键，避免把并发冲突误报成独立成功写入。
            try:
                db.execute('insert into expected values (?,?,?,?,?,?)', (job['label'], telegram, date, int(value), at, number))
            except sqlite3.IntegrityError as e:
                raise ValueError('导入样本存在重复业务键，混合实验须使用不重叠样本') from e
    require(count == job['rows'], f'{path}: 行数 {count} != {job["rows"]}')
    require(dirty == count * 2 // 100, f'{path}: 脏行数 {dirty} 不等于 2%')
    db.commit()
    return {'sample': str(path), 'sample_sha256': checksum(path), 'rows': count,
            'expected_rejected': dirty, 'expected_sync_400': bad_http}


def download(client, path, target):
    # curl 直接记录收到第一个字节的时刻。会话 Cookie 经 stdin 传递，避开命令行和归档。
    cookie = '; '.join(k + '=' + v for k, v in client.cookies.items())
    result = subprocess.run(['curl', '--disable', '--noproxy', '*', '--silent', '--show-error', '--max-time', '300',
                             '--header', '@-', '--output', str(target), '--write-out',
                             '%{response_code} %{size_download} %{time_starttransfer} %{time_total}',
                             f'http://127.0.0.1:{client.port}{path}'], input=f'Cookie: {cookie}\n',
                            capture_output=True, check=True, text=True)
    status, size, first_byte, total = result.stdout.split()
    require(status == '200' and int(size) == target.stat().st_size, f'下载 {path} 状态或字节数不符')
    return {'bytes': int(size), 'sha256': checksum(target), 'ttfb_seconds': float(first_byte),
            'ttfb_source': 'curl time_starttransfer', 'curl_write_out': result.stdout, 'download_seconds': float(total)}


def verify_export(path, expected):
    rows = escaped = 0
    sheet_counts = []
    if path.suffix == '.csv':
        with path.open(encoding='utf-8-sig', newline='') as f:
            reader = csv.reader(f)
            require(next(reader, None) is not None, 'CSV 缺少表头')
            for cells in reader:
                rows += 1
                escaped += "'=SUM(A1:A2)" in cells
    else:
        with ZipFile(path) as z:
            sentinel_ids = set()
            if 'xl/sharedStrings.xml' in z.namelist():
                with z.open('xl/sharedStrings.xml') as f:
                    index = 0
                    for _, el in ET.iterparse(f, events=('end',)):
                        if el.tag == NS + 'si':
                            if ''.join(el.itertext()) == "'=SUM(A1:A2)":
                                sentinel_ids.add(str(index))
                            index += 1
                            el.clear()
            sheets = [n for n in z.namelist() if re.fullmatch(r'xl/worksheets/sheet\d+\.xml', n)]
            require(sheets, 'XLSX 缺少工作表')
            for name in sorted(sheets, key=lambda n: int(re.search(r'(\d+)\.xml$', n).group(1))):
                state = {'rows': 0, 'escaped': 0, 'cell_type': '', 'text': None}
                parser = expat.ParserCreate(namespace_separator='}')
                parser.buffer_text = True
                def begin(tag, attrs):
                    tag = tag.rsplit('}', 1)[-1]
                    if tag == 'row':
                        state['rows'] += 1
                    elif tag == 'f':
                        raise ValueError(f'{name}: 发现公式')
                    elif tag == 'c':
                        state['cell_type'] = attrs.get('t', '')
                    elif tag in ('t', 'v'):
                        state['text'] = []
                def text(data):
                    if state['text'] is not None:
                        state['text'].append(data)
                def end(tag):
                    if tag.rsplit('}', 1)[-1] in ('t', 'v') and state['text'] is not None:
                        value = ''.join(state['text'])
                        state['escaped'] += (value in sentinel_ids if state['cell_type'] == 's' else value == "'=SUM(A1:A2)")
                        state['text'] = None
                parser.StartElementHandler, parser.EndElementHandler, parser.CharacterDataHandler = begin, end, text
                with z.open(name) as f:
                    while block := f.read(1024 * 1024):
                        parser.Parse(block, False)
                    parser.Parse(b'', True)
                require(state['rows'] >= 1, f'{name}: 缺少表头')
                sheet_counts.append(state['rows'] - 1)
                rows += state['rows'] - 1
                escaped += state['escaped']
        sheet_rows = int(os.environ.get('PERF_SHEET_ROWS', '500000'))
        require(sheet_rows >= 2 and len(sheet_counts) == max(1, (expected + sheet_rows - 2) // (sheet_rows - 1)),
                f'工作表数量不符，配置每表 {sheet_rows} 行')
        require(all(n == sheet_rows - 1 for n in sheet_counts[:-1]), '中间工作表未填满')
    require(rows == expected, f'导出行数 {rows} != {expected}')
    require(escaped == expected // 100, f'公式转义行数 {escaped} 错误')
    return {'rows': rows, 'sheets': len(sheet_counts), 'sheet_rows': sheet_counts, 'escaped_formula_cells': escaped}


def verify_errors(path, label, db):
    found = 0
    for sheet, number, cells in workbook_rows(path):
        if number == 1:
            require(cells == ['工作表序号', '原行号', *HEAD, '错误原因'], '回执表头不符')
            continue
        require(len(cells) == 7 and cells[6], '回执行列或原因缺失')
        position = (label, int(float(cells[0])), int(float(cells[1])))
        expected = db.execute('select telegram,date,value,at from errors where label=? and sheet=? and rownum=?', position).fetchone()
        safe = lambda text: "'" + text if text and text[0] in '=+-@\t\r\n' else text
        require(expected is not None and [safe(x) for x in expected] == cells[2:6], f'回执行不符: {position}')
        db.execute('delete from errors where label=? and sheet=? and rownum=?', position)
        found += 1
    require(db.execute('select count(*) from errors where label=?', (label,)).fetchone()[0] == 0, '回执缺少原始行')
    db.commit()
    return found


def verify_db(db):
    # 仅取样本的业务键和数值，额外保存基线行不会被误判为导入成功。
    proc = sql_stream("COPY (SELECT e.external_user_id, s.stat_date, s.message_count, to_char(s.synced_at AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS\"Z\"') FROM speech_daily_stat s JOIN external_identity e ON e.user_id=s.user_id AND e.provider='TELEGRAM') TO STDOUT WITH CSV")
    matched = 0
    for telegram, date, value, at in csv.reader(proc.stdout):
        row = db.execute('select value,at from expected where telegram=? and date=?', (telegram, date)).fetchone()
        if row is not None:
            require((int(value), at) == (row[0], row[1]), f'数据库值不符: {telegram} {date}')
            db.execute('delete from expected where telegram=? and date=?', (telegram, date))
            matched += 1
        else:
            member = int(telegram) - 7_000_000_000
            require(member > 0 and member % 2 == 0 and date == '2024-01-01' and value == '0'
                    and at == '2024-01-01T00:00:00Z', f'数据库出现非预期采样: {telegram} {date} {at}')
    require(proc.wait() == 0, '数据库核对查询失败')
    missing = db.execute('select count(*) from expected').fetchone()[0]
    require(missing == 0, f'数据库缺少 {missing} 条预期采样')
    return matched


def run_job(job, client, directory, barrier):
    label, kind = job['label'], job['kind']
    if barrier is not None:
        barrier.wait()
    if kind == 'sync':
        started_at, started_mono = utc(), time.monotonic()
        counts, mismatches = {}, []
        for _, number, row in input_rows(Path(job['sample'])):
            if number == 1:
                continue
            telegram, date, value, at = row
            payload = json.dumps({'telegramUserId': int(telegram), 'statDate': date, 'messageCount': int(value), 'sampledAt': at}).encode()
            status, data, _ = client.request('PUT', '/api/v1/admin/incentives/speech-samples', payload, {'Content-Type': 'application/json'})
            counts[str(status)] = counts.get(str(status), 0) + 1
            expected = 400 if date == 'invalid-date' or value == '-1' else 204
            if status != expected:
                mismatches.append({'row': number, 'expected': expected, 'status': status,
                                   'body': data.decode('utf-8', errors='replace')})
        duration_ms, finished_at = (time.monotonic() - started_mono) * 1000, utc()
        result = {'kind': 'sync', 'status': 'SUCCEEDED' if not mismatches else 'FAILED',
                  'startedAt': started_at, 'finishedAt': finished_at, 'durationMs': duration_ms,
                  'http_status_counts': counts, 'mismatches': mismatches, 'processedRows': sum(counts.values())}
        dump(directory / (label + '.json'), result)
        return result
    if kind == 'export':
        payload = {'dataset': 'audit-logs', 'format': job.get('format', 'XLSX'),
                   'from': '2024-01-01T00:00:00Z', 'to': '2025-01-01T00:00:00Z'}
        if 'readStrategy' in job:
            payload['readStrategy'] = job['readStrategy']
        submitted = client.json('POST', ROOT + '/exports', payload)
    else:
        query = '?' + urlencode({'writeStrategy': job['writeStrategy']}) if 'writeStrategy' in job else ''
        attempts = []
        # 上传许可在文件落盘及任务登记后释放。短间隔重试保留四个任务的重叠窗口。
        for _ in range(24):
            status, data, headers_seconds = client.request('POST', ROOT + '/imports/speech-samples' + query,
                                                         upload=Path(job['sample']))
            attempts.append({'utc': utc(), 'status': status, 'response_headers_seconds': headers_seconds,
                             'body': data.decode('utf-8', errors='replace')})
            dump(directory / (label + '-submissions.json'), attempts)
            if status == 202:
                submitted = json.loads(data)
                break
            require(status == 503, f'{label}: 提交 HTTP {status}: {data[:1000]}')
            time.sleep(.25)
        else:
            raise RuntimeError(f'{label}: 导入提交 503 重试耗尽')
    job_id = submitted['id']
    while True:
        result = client.json('GET', ROOT + '/' + quote(job_id))
        dump(directory / (label + '.json'), result)
        if result['status'] in TERMINAL:
            return result
        require(result['status'] in ('PENDING', 'RUNNING'), f'未知任务状态 {result["status"]}')
        time.sleep(1)


def online(client, rps, start, stop, records):
    # 到期请求立即交给独立线程，排队延迟单独记录，不以响应速度限制发起频率。
    def request(seq, scheduled):
        started_utc = utc()
        began = time.monotonic()
        status, error = '', ''
        try:
            status, _, _ = client.request('GET', '/api/v1/admin/audit-logs?page=0&size=20')
            if status != 200:
                error = 'HTTP ' + str(status)
        except Exception as e:
            error = type(e).__name__ + ': ' + str(e)
        finished = time.monotonic()
        records.append((seq, started_utc, scheduled, began, finished, (began - scheduled) * 1000,
                        (finished - began) * 1000, status, error))
    with concurrent.futures.ThreadPoolExecutor(max_workers=128) as pool:
        seq = 0
        while not stop.is_set():
            scheduled = start + seq / rps
            if stop.wait(max(0, scheduled - time.monotonic())):
                break
            pool.submit(request, seq, scheduled)
            seq += 1


def main(case):
    config = json.loads((case / 'case.json').read_text())
    jobs, rps = config['jobs'], config.get('rps', 0)
    require(jobs and isinstance(rps, (int, float)) and 0 <= rps <= 50, 'jobs 或 rps 无效')
    labels = [j['label'] for j in jobs]
    require(len(labels) == len(set(labels)) and all(re.fullmatch(r'[A-Za-z0-9_-]+', x) for x in labels), 'label 无效或重复')
    for j in jobs:
        require(j['kind'] in ('export', 'import', 'sync') and isinstance(j['rows'], int) and j['rows'] > 0, '任务参数无效')
        if 'sample' in j:
            j['sample'] = str((case / j['sample']).resolve(strict=True))
        if j['kind'] == 'export':
            require(j.get('format', 'XLSX') in ('XLSX', 'CSV'), '导出格式须为 XLSX 或 CSV')
        if j['kind'] == 'sync':
            require(j['rows'] <= 20000, '同步逐条基线最多 20000 行')
    directory = case / 'jobs'
    directory.mkdir(mode=0o700, exist_ok=True)
    client = Client(int(os.environ['PERF_HTTP_PORT']))
    client.json('GET', '/api/v1/public/ping')
    client.json('POST', '/api/v1/public/auth/login', {'username': 'perf_operator', 'password': os.environ['PERF_ADMIN_PASSWORD']})
    client.json('GET', '/api/v1/public/ping')
    members = int(db_scalar("SELECT count(*) FROM external_identity WHERE provider='TELEGRAM'"))
    with tempfile.TemporaryDirectory(prefix='benchmark-workload-') as tmp:
        db = sqlite3.connect(Path(tmp) / 'expected.sqlite')
        db.executescript('CREATE TABLE expected(label TEXT, telegram TEXT, date TEXT, value INTEGER, at TEXT, rownum INTEGER, UNIQUE(telegram,date)); CREATE TABLE errors(label TEXT, sheet INTEGER, rownum INTEGER, telegram TEXT, date TEXT, value TEXT, at TEXT, PRIMARY KEY(label,sheet,rownum));')
        verification = {}
        for job in jobs:
            if job['kind'] in ('import', 'sync'):
                verification[job['label']] = prepare(job, db, members)
        workers = 1 if config.get('sequential') else len(jobs)
        barrier = threading.Barrier(workers + 1)
        stop, records = threading.Event(), []
        failures = []
        if config.get('group') == 'B':
            snapshot = client.json('GET', '/actuator/metrics/hikaricp.connections.usage')
            snapshot['captured_at'] = utc()
            dump(case / 'hikari-before.json', snapshot)
        if config.get('group') == 'C':
            capture_wal(case / 'wal-before.json', 'before barrier release')
        with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as pool:
            # 顺序条件的第二项在同一工作线程等前一项终态后提交，只有首批线程参与起跑同步。
            futures = {pool.submit(run_job, job, Client(client.port, client.cookies), directory,
                                   barrier if index < workers else None): job for index, job in enumerate(jobs)}
            traffic = None
            if rps:
                warmup_start = time.monotonic()
                traffic = threading.Thread(target=online, args=(Client(client.port, client.cookies), rps, warmup_start, stop, records))
                traffic.start()
                time.sleep(max(0, warmup_start + 2 - time.monotonic()))
            start_iso, start_mono = utc(), time.monotonic()
            barrier.wait()
            results = {}
            for f in concurrent.futures.as_completed(futures):
                job = futures[f]
                try:
                    results[job['label']] = f.result()
                except Exception as e:
                    failures.append(f'{job["label"]}: {e}')
            end_mono, end_iso = time.monotonic(), utc()
            stop.set()
            if config.get('group') == 'C' and not failures:
                capture_wal(case / 'wal-after.json', 'after all jobs terminal')
            if traffic:
                traffic.join()
        dump(case / 'window.json', {'start': start_iso, 'end': end_iso})
        if config.get('group') == 'B':
            snapshot = client.json('GET', '/actuator/metrics/hikaricp.connections.usage')
            snapshot['captured_at'] = utc()
            dump(case / 'hikari-after.json', snapshot)
        normalized = []
        for seq, started_at, scheduled, began, finished, queue_ms, latency_ms, status, error in sorted(records):
            phase = 'warmup' if scheduled < start_mono else ('window' if scheduled <= end_mono else 'after')
            normalized.append((seq, started_at, phase, scheduled - start_mono, began - start_mono,
                               finished - start_mono, queue_ms, latency_ms, (finished - scheduled) * 1000, status, error))
        with (case / 'online.csv').open('w', newline='') as f:
            writer = csv.writer(f)
            writer.writerow(['sequence', 'utc', 'phase', 'scheduled_s', 'started_s', 'finished_s', 'queue_ms',
                             'latency_ms', 'scheduled_latency_ms', 'status', 'error'])
            writer.writerows(normalized)
        measured = [row for row in normalized if row[2] == 'window']
        pending = max_pending = 0
        for at, change in sorted([(r[3], 1) for r in normalized] + [(r[4], -1) for r in normalized],
                                 key=lambda event: (event[0], -event[1])):
            if at > end_mono - start_mono:
                break
            pending += change
            if at < 0:
                max_pending = pending
            else:
                max_pending = max(max_pending, pending)
        def distribution(values):
            values = sorted(values)
            def percentile(p):
                return values[max(0, __import__('math').ceil(len(values) * p) - 1)] if values else None
            return {'p50': percentile(.5), 'p95': percentile(.95), 'p99': percentile(.99), 'max': max(values, default=None)}
        errors = sum(bool(r[10]) for r in measured)
        dump(case / 'online.json', {'rps': rps, 'requests': len(measured), 'errors': errors,
                                    'error_rate': errors / len(measured) if measured else None,
                                    'warmup_requests': sum(r[2] == 'warmup' for r in normalized),
                                    'max_queue_ms': max((r[6] for r in measured), default=None), 'max_pending': max_pending,
                                    'latency_ms': distribution([r[7] for r in measured]),
                                    'scheduled_latency_ms': distribution([r[8] for r in measured])})
        require(not failures, '; '.join(failures))
        for job in jobs:
            label, kind, result = job['label'], job['kind'], results[job['label']]
            require(result['status'] == 'SUCCEEDED', f'{label}: 终态 {result["status"]}')
            require(result['processedRows'] == job['rows'], f'{label}: 处理行数错误')
            if kind == 'sync':
                # 单条接口对未绑定会员返回 204；其他非法行返回 400。
                codes = result['http_status_counts']
                expected_400 = verification[label]['expected_sync_400']
                require(set(codes) <= {'204', '400'} and codes.get('400', 0) == expected_400
                        and codes.get('204', 0) == job['rows'] - expected_400, f'{label}: 同步响应异常 {codes}')
                continue
            require(result['totalRows'] == job['rows'], f'{label}: 总行数错误')
            require(result['direction'] == kind.upper(), f'{label}: 方向错误')
            require(result['dataset'] == ('audit-logs' if kind == 'export' else 'speech-samples'), f'{label}: 数据集错误')
            strategy = 'readStrategy' if kind == 'export' else 'writeStrategy'
            if strategy in job:
                require(result['params'][strategy] == job[strategy], f'{label}: 执行策略不符')
            if kind == 'export':
                fmt = job.get('format', 'XLSX')
                require(result['failedRows'] == 0 and result['resultAvailable'] and result['format'] == fmt, f'{label}: 导出终态不符')
                target = directory / (label + '.' + fmt.lower())
                verification[label] = download(client, ROOT + '/' + result['id'] + '/result', target)
                verification[label].update(verify_export(target, job['rows']))
                require(result['fileSizeBytes'] == target.stat().st_size, f'{label}: 文件大小不符')
            else:
                require(result['format'] == Path(job['sample']).suffix[1:].upper()
                        and result['fileSizeBytes'] == Path(job['sample']).stat().st_size, f'{label}: 上传文件元数据不符')
                expected = verification[label]['expected_rejected']
                require(result['failedRows'] == expected and result['errorsAvailable'] == (expected > 0), f'{label}: 导入拒绝数不符')
                if expected:
                    target = directory / (label + '-errors.xlsx')
                    verification[label]['receipt'] = download(client, ROOT + '/' + result['id'] + '/errors', target)
                    verification[label]['receipt']['rows'] = verify_errors(target, label, db)
        if any(j['kind'] in ('import', 'sync') for j in jobs):
            verification['database_matched_rows'] = verify_db(db)
        dump(case / 'verification.json', verification)


if __name__ == '__main__':
    try:
        require(len(sys.argv) == 2, '用法: workload.py CASE_DIR')
        main(Path(sys.argv[1]).resolve(strict=True))
    except Exception as error:
        print(f'workload: {error}', file=sys.stderr)
        sys.exit(1)
