#!/usr/bin/env python3
"""不启动服务的业务驱动检查；有烟测产物时复核真实错误回执。"""
import csv
import json
import os
from pathlib import Path
import sqlite3
import tempfile
import threading
import unittest
import zipfile
from unittest.mock import patch

import workload


class WorkloadTests(unittest.TestCase):
    def test_wal_reading_uses_marked_postgres_instance(self):
        from io import StringIO
        from unittest.mock import Mock
        reading = {'marker': 'transfer-v1', 'lsn': '0/20', 'position_bytes': 32,
                   'utc': '2026-01-01T00:00:00.000000Z'}
        with tempfile.TemporaryDirectory() as tmp:
            target = Path(tmp) / 'wal-before.json'
            process = Mock(stdout=StringIO(json.dumps(reading)))
            process.wait.return_value = 0
            with patch.object(workload, 'sql_stream', return_value=process) as sql:
                workload.capture_wal(target, 'before barrier release')
            query, database = sql.call_args.args
            self.assertEqual(database, 'postgres')
            self.assertIn("current_setting('student_union.benchmark', true)", query)
            self.assertIn('pg_current_wal_insert_lsn()', query)
            self.assertIn("pg_wal_lsn_diff(lsn, '0/0')::bigint", query)
            self.assertIn('clock_timestamp()', query)
            self.assertEqual(json.loads(target.read_text()), reading | {
                'instance': 'dedicated benchmark PostgreSQL', 'capture_moment': 'before barrier release'})
            target.unlink()
            process.stdout = StringIO(json.dumps(reading | {'marker': None}))
            with patch.object(workload, 'sql_stream', return_value=process):
                with self.assertRaises(ValueError):
                    workload.capture_wal(target, 'before barrier release')
            self.assertFalse(target.exists())

    def test_c_wal_brackets_sync_and_precedes_verification(self):
        events = []
        class Client:
            def __init__(self, port, cookies=None):
                self.port, self.cookies = port, {}
            def json(self, *args):
                return {}
        def run_job(job, client, directory, barrier):
            barrier.wait()
            events.append('job')
            return {'status': 'SUCCEEDED', 'processedRows': 1, 'http_status_counts': {'204': 1}}
        def capture(path, moment):
            events.append(path.name)
        def verify(db):
            events.append('verify')
            return 1
        with tempfile.TemporaryDirectory() as tmp, patch.dict(os.environ, {
                'PERF_HTTP_PORT': '1', 'PERF_ADMIN_PASSWORD': 'test'}):
            root = Path(tmp)
            config = {'group': 'C', 'jobs': [{'label': 'sync', 'kind': 'sync', 'rows': 1}]}
            with patch.object(workload, 'Client', Client), patch.object(workload, 'db_scalar', return_value='1'), \
                 patch.object(workload, 'prepare', return_value={'expected_sync_400': 0}), \
                 patch.object(workload, 'run_job', side_effect=run_job), \
                 patch.object(workload, 'capture_wal', side_effect=capture), \
                 patch.object(workload, 'verify_db', side_effect=verify):
                (root / 'case.json').write_text(json.dumps(config))
                workload.main(root)
                self.assertEqual(events, ['wal-before.json', 'job', 'wal-after.json', 'verify'])
                events.clear()
                config['group'] = 'A'
                (root / 'case.json').write_text(json.dumps(config))
                workload.main(root)
                self.assertEqual(events, ['job', 'verify'])

    def test_sync_checks_each_response(self):
        class Client:
            def request(self, method, path, body, headers):
                sample = json.loads(body)
                status = 400 if sample['statDate'] == 'invalid-date' or sample['messageCount'] < 0 else 204
                return status, b'', 0
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            sample = root / 'sample.csv'
            with sample.open('w', newline='') as f:
                writer = csv.writer(f)
                writer.writerow(workload.HEAD)
                writer.writerows([['7000000001', '2024-01-01', '3', '2024-01-01T12:00:00Z'],
                                 ['7000000002', 'invalid-date', '3', '2024-01-01T12:00:00Z'],
                                 ['9000000000', '2024-01-01', '3', '2024-01-01T12:00:00Z']])
            result = workload.run_job({'label': 'sync', 'kind': 'sync', 'sample': str(sample)},
                                      Client(), root, threading.Barrier(1))
            self.assertEqual(result['http_status_counts'], {'204': 2, '400': 1})
            self.assertEqual(result['status'], 'SUCCEEDED')
            self.assertEqual(result['processedRows'], 3)
            self.assertGreaterEqual(result['durationMs'], 0)
            self.assertEqual(json.loads((root / 'sync.json').read_text()), result)
            with patch.object(Client, 'request', return_value=(204, b'', 0)):
                bad = workload.run_job({'label': 'bad', 'kind': 'sync', 'sample': str(sample)},
                                       Client(), root, threading.Barrier(1))
            self.assertEqual(bad['status'], 'FAILED')
            self.assertEqual(bad['mismatches'][0]['row'], 3)

    def test_online_scheduler_records_scheduled_and_finished(self):
        stop, records = threading.Event(), []
        class Client:
            def request(self, method, path):
                if len(records) >= 2:
                    stop.set()
                return 200, b'', 0
        start = workload.time.monotonic()
        workload.online(Client(), 50, start, stop, records)
        self.assertGreaterEqual(len(records), 3)
        for row in records:
            self.assertGreaterEqual(row[3], row[2])
            self.assertGreaterEqual(row[4], row[3])
            self.assertEqual(row[7], 200)

    def test_csv_and_xlsx_export(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / 'audit.csv'
            source.write_text('header\n' + 'ok\n' * 99 + "'=SUM(A1:A2)\n")
            self.assertEqual(workload.verify_export(source, 100)['rows'], 100)
            xlsx = root / 'audit.xlsx'
            with zipfile.ZipFile(xlsx, 'w') as z:
                for sheet in (1, 2):
                    rows = ['<row r="1"><c r="A1" t="inlineStr"><is><t>head</t></is></c></row>']
                    for n in range(2, 52):
                        text = "'=SUM(A1:A2)" if sheet == 2 and n == 51 else 'ok'
                        rows.append(f'<row r="{n}"><c r="A{n}" t="inlineStr"><is><t>{text}</t></is></c></row>')
                    z.writestr(f'xl/worksheets/sheet{sheet}.xml',
                               '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>'
                               + ''.join(rows) + '</sheetData></worksheet>')
            with patch.dict(os.environ, {'PERF_SHEET_ROWS': '51'}):
                result = workload.verify_export(xlsx, 100)
            self.assertEqual(result['sheet_rows'], [50, 50])
            self.assertEqual(result['escaped_formula_cells'], 1)

    def test_real_bad_receipt(self):
        root = Path(__file__).resolve().parents[2] / 'docs/benchmarks/fesod-import-export/raw/smoke-g1'
        sample, receipt = root / 'samples/speech-samples.csv', root / 'errors.xlsx'
        if not sample.is_file() or not receipt.is_file():
            self.skipTest('未提供 smoke-g1 原始样本和错误回执')
        db = sqlite3.connect(':memory:')
        db.executescript('CREATE TABLE expected(label TEXT, telegram TEXT, date TEXT, value INTEGER, at TEXT, rownum INTEGER, UNIQUE(telegram,date)); CREATE TABLE errors(label TEXT, sheet INTEGER, rownum INTEGER, telegram TEXT, date TEXT, value TEXT, at TEXT, PRIMARY KEY(label,sheet,rownum));')
        result = workload.prepare({'label': 'real', 'kind': 'import', 'sample': str(sample), 'rows': 100000}, db, 100000)
        self.assertEqual(result['expected_rejected'], 2000)
        self.assertEqual(workload.verify_errors(receipt, 'real', db), 2000)


if __name__ == '__main__':
    unittest.main()
