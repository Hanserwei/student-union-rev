#!/usr/bin/env python3
"""汇总口径的轻量自检：python3 -m unittest discover -s scripts/benchmark -p test_summarize.py。"""
from datetime import datetime, timezone
from decimal import Decimal
import json
from pathlib import Path
import tempfile
import unittest

from unittest.mock import patch

import summarize


class SummaryChecks(unittest.TestCase):
    def test_nearest_rank_and_duration(self):
        result = summarize.distribution([Decimal(x) for x in ('1', '2', '3')], 'test')
        self.assertEqual((result['p50'], result['p95'], result['p99']), (2, 3, 3))
        self.assertEqual(summarize.duration_ms('PT0.000123456S'), Decimal('0.123456'))
        self.assertIsNone(summarize.distribution([], 'test')['max'])

    def test_gc_classification(self):
        cases = [('GC(1) Pause Young 1.0ms', 'gc', 'pause'),
                 ('GC(1) Pause Full 4.0ms', 'gc', 'full'),
                 ('GC(1) Pause Degenerated GC 4.0ms', 'gc', 'degenerated'),
                 ('GC(1) Concurrent Mark 5.0ms', 'gc', 'concurrent'),
                 ('GC(1) Evacuate Collection Set 1.0ms', 'gc,phases', 'subphase'),
                 ('Allocation Stall (worker) 3.0ms', 'gc', 'allocation_stall'),
                 ('GC(1) To-space exhausted', 'gc', 'to_space_exhausted')]
        for message, tags, expected in cases:
            self.assertEqual(summarize.classify_gc(message, tags), expected)

    def test_padded_gc_tags_and_deduplicated_incidents(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'gc.log'
            path.write_text('[2026-01-01T00:00:01.000+0000][1s][info][gc,start    ] GC(1) Pause Full\n'
                            '[2026-01-01T00:00:01.002+0000][1s][info][gc          ] GC(1) Pause Full 2.0ms\n'
                            '[2026-01-01T00:00:01.003+0000][1s][info][gc,phases   ] GC(2) Y: Pause Mark End 0.01ms\n')
            start = summarize.timestamp('2026-01-01T00:00:00Z')
            end = summarize.timestamp('2026-01-01T00:00:02Z')
            categories, pauses, present, incidents = summarize.gc_log(path, Path(directory) / 'window.log', start, end, [])
            self.assertTrue(present)
            self.assertEqual(len(incidents['full']), 1)
            self.assertEqual(len(pauses), 2)
            self.assertEqual(categories['pause'], 1)

    def test_import_submissions_are_not_jobs(self):
        with tempfile.TemporaryDirectory() as directory:
            case = Path(directory)
            (case / 'jobs').mkdir()
            (case / 'jobs/import.json').write_text(json.dumps({'status': 'SUCCEEDED', 'processedRows': 10, 'durationMs': 1000}))
            (case / 'jobs/import-submissions.json').write_text(json.dumps([{'status': 202}]))
            jobs = summarize.load_jobs(case, {'jobs': [{'label': 'import'}]}, [])
            self.assertEqual(list(jobs), ['import'])
            self.assertEqual(summarize.summarize_jobs(jobs, Decimal(1000))['window_rows_per_second'], 10)
            self.assertEqual(list(summarize.load_jobs(case, {}, [])), ['import'])

    def test_online_scheduled_window_phase(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'online.csv'
            path.write_text('utc,phase,latency_ms\n2026-01-01T00:00:01Z,warmup,2\n'
                            '2026-01-01T00:00:03Z,window,9\n')
            result = summarize.read_samples(path, summarize.timestamp('2026-01-01T00:00:00Z'),
                                            summarize.timestamp('2026-01-01T00:00:02Z'), [], online=True)
            self.assertEqual(result['samples'], 1)
            self.assertEqual(result['fields']['latency_ms']['max'], 9)

    def test_legacy_heap_utc_and_unwindowed_samples(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'heap.csv'
            start = summarize.timestamp('2026-01-01T00:00:01Z')
            end = summarize.timestamp('2026-01-01T00:00:02Z')
            path.write_text('utc,heap_used_bytes\n2026-01-01T00:00:00Z,10\n2026-01-01T00:00:01Z,20\n')
            result = summarize.read_heap(path, start, end)
            self.assertTrue(result['window_filtered'])
            self.assertEqual(result['heap_used_bytes']['max'], 20)
            self.assertEqual(result['samples'], 1)
            path.write_text('elapsed_seconds,heap_used_bytes\n0,10\n1,20\n')
            result = summarize.read_heap(path, start, end)
            self.assertFalse(result['window_filtered'])
            self.assertEqual(result['samples'], 2)

    def test_event_enablement_requires_complete_bounds_and_zero_threshold(self):
        early = summarize.timestamp('2026-01-01T00:00:00Z')
        start = summarize.timestamp('2026-01-01T00:00:01Z')
        end = summarize.timestamp('2026-01-01T00:00:02Z')
        late = summarize.timestamp('2026-01-01T00:00:03Z')
        def setting(name, value):
            return {'type': 'jdk.ActiveSetting', 'values': {'id': 42, 'startTime': early.isoformat(), 'name': name, 'value': value}}
        events = [setting('enabled', 'true'), setting('threshold', '0 ns')]
        self.assertTrue(summarize.enabled_for_window(events, '42', start, end, (early, late)))
        self.assertFalse(summarize.enabled_for_window(events, '42', start, end, (start, start)))
        events[1] = setting('threshold', '20 ms')
        self.assertFalse(summarize.enabled_for_window(events, '42', start, end, (early, late)))

    def test_short_window_brackets_real_counters(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'metrics.csv'
            path.write_text('utc,process_cpu_seconds_total,heap_used_bytes\n'
                            '2026-01-01T00:00:00Z,1,100\n'
                            '2026-01-01T00:00:02Z,3,200\n')
            start = datetime(2026, 1, 1, 0, 0, 0, 500000, tzinfo=timezone.utc)
            end = datetime(2026, 1, 1, 0, 0, 1, tzinfo=timezone.utc)
            result = summarize.read_samples(path, start, end, [])
            self.assertEqual(result['samples'], 0)
            self.assertEqual(result['bracket']['counters']['process_cpu_seconds_total']['delta'], 2)
            self.assertNotIn('heap_used_bytes', result['bracket']['counters'])

    def test_timestamp_310_formats(self):
        expected = datetime(2026, 1, 1, 0, 0, 0, 123456, tzinfo=timezone.utc)
        self.assertEqual(summarize.timestamp('2026-01-01T00:00:00.123456789Z'), expected)
        self.assertEqual(summarize.timestamp('2026-01-01T01:00:00.123456789+0100'), expected)
        self.assertEqual(summarize.timestamp('2026-01-01T00:00:00.1Z').microsecond, 100000)

    def test_evacuation_failures_are_separate_from_pause_category(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'gc.log'
            path.write_text(''.join(f'[2026-01-01T00:00:01.000+0000][gc] {message}\n' for message in (
                'GC(1) Pause Young (Evacuation Failure: Allocation) 2ms',
                'GC(1) Evacuation Failure: Allocation / Pinned',
                'GC(2) Evacuation Failure: Pinned', 'GC(3) To-space exhausted')))
            start = summarize.timestamp('2026-01-01T00:00:00Z')
            end = summarize.timestamp('2026-01-01T00:00:02Z')
            categories, pauses, _, incidents = summarize.gc_log(path, path.with_name('out'), start, end, [])
            self.assertEqual(categories['pause'], 1)
            self.assertEqual(len(pauses), 1)
            self.assertEqual(incidents['evacuation_allocation_failure'], {'1', '3'})

    def test_sample_wal_bracket_uses_completed_row(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'metrics.csv'
            path.write_text('utc,wal_bytes_since_start,pg_xact_commit\n'
                            '2026-01-01T00:00:00Z,10,1\n2026-01-01T00:00:01Z,20,2\n'
                            '2026-01-01T00:00:02Z,30,3\n2026-01-01T00:00:04Z,50,5\n')
            start = summarize.timestamp('2026-01-01T00:00:01.5Z')
            end = summarize.timestamp('2026-01-01T00:00:03Z')
            metrics = summarize.read_samples(path, start, end, [])
            self.assertEqual(metrics['bracket']['counters']['pg_xact_commit']['delta'], 4)
            self.assertEqual(summarize.wal_metrics(Path(directory), metrics, start, end, [])['delta_bytes'], 40)
            for name, utc, pos in [('before', '2026-01-01T00:00:01Z', 100), ('after', '2026-01-01T00:00:03Z', 170)]:
                (Path(directory) / f'wal-{name}.json').write_text(json.dumps({'utc': utc, 'lsn': '0/1', 'position_bytes': pos}))
            self.assertEqual(summarize.wal_metrics(Path(directory), metrics, start, end, [])['delta_bytes'], 70)

    def test_summary_coverage_interior_and_data_loss(self):
        with tempfile.TemporaryDirectory() as directory:
            case = Path(directory)
            run = case / 'run'
            run.mkdir()
            (case / 'case.json').write_text('{}')
            (case / 'window.json').write_text(json.dumps({'start': '2026-01-01T00:00:00Z', 'end': '2026-01-01T00:00:10Z'}))
            (run / 'profile.jfr').write_bytes(b'jfr')
            (run / 'gc.log').write_text('[2026-01-01T00:00:05.000+0000][gc] GC(1) Pause Young 10ms\n')
            bounds = 'bounds\t2025-12-31T23:59:59Z\t2026-01-01T00:00:11Z\n'
            for number, name in enumerate(('jdk.GCPhasePause', 'jdk.VirtualThreadPinned', 'jdk.ZAllocationStall'), 1):
                bounds += f'type\t{number}\t{name}\nsetting\t{number}\t2025-12-31T23:59:59Z\tenabled\ttrue\nsetting\t{number}\t2025-12-31T23:59:59Z\tthreshold\t0 ns\n'
            def run_summary(events):
                outputs = ['', json.dumps({'recording': {'events': events}}), bounds]
                with patch.object(summarize.subprocess, 'run', side_effect=[type('Result', (), {'stdout': text})() for text in outputs]):
                    summarize.summarize(case)
                return json.loads((case / 'summary.json').read_text())
            result = run_summary([])
            self.assertFalse(result['gc']['jfr_pause_coverage_confirmed'])
            self.assertIsNone(result['gc']['pause_pct'])
            self.assertEqual(result['gc']['unmatched_interior_log_pauses'], 1)
            (run / 'gc.log').write_text('[2026-01-01T00:00:00.002+0000][gc] GC(1) Pause Young 10ms\n')
            self.assertTrue(run_summary([])['gc']['jfr_pause_coverage_confirmed'])
            loss = {'type': 'jdk.DataLoss', 'values': {'startTime': '2026-01-01T00:00:05.000000001Z', 'amount': 100}}
            result = run_summary([loss])
            self.assertEqual(result['jfr']['data_loss']['observed_count'], 1)
            self.assertFalse(result['jfr']['pinned']['coverage_confirmed'])
            self.assertIsNone(result['jfr']['pinned']['observed_count'])
            previous = (case / 'summary.json').read_text()
            with patch.object(Path, 'replace', side_effect=OSError('replace failed')):
                with self.assertRaises(OSError):
                    run_summary([])
            self.assertEqual((case / 'summary.json').read_text(), previous)
            self.assertFalse(list(case.glob('.summary-*')))



if __name__ == '__main__':
    unittest.main()
