#!/usr/bin/env python3
"""采样器纯逻辑自检：python3 -m unittest discover -s scripts/benchmark -p 'test_sample.py'。"""
import csv
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from urllib.error import HTTPError

import sample
import verify


class SampleChecks(unittest.TestCase):
    def test_heap_pool_discovery(self):
        def data(*names):
            return {"availableTags": [{"tag": "id", "values": list(names)}]}
        self.assertEqual(sample.old_gen_pool(data("G1 Eden Space", "G1 Old Gen")), "G1 Old Gen")
        self.assertEqual(sample.old_gen_pool(data("Eden Space", "Tenured Gen")), "Tenured Gen")
        for name in ("G1 Old Gen", "PS Old Gen", "ZGC Old Generation", "Shenandoah Old Gen"):
            with self.subTest(pool=name):
                self.assertEqual(sample.old_gen_pool(data(name)), name)
        self.assertIsNone(sample.old_gen_pool(data("Shenandoah")))
        self.assertIsNone(sample.old_gen_pool(data("ZHeap")))
        self.assertIsNone(sample.old_gen_pool(data("Eden", "Survivor")))
        self.assertIsNone(sample.old_gen_pool(data("Old A", "Old B")))

    def test_metric_missing_and_fractional(self):
        with patch.object(sample, "metric_data", return_value={"measurements": [
                {"statistic": "TOTAL_TIME", "value": 0.125}]}):
            self.assertEqual(sample.metric(1, "usage", statistic="TOTAL_TIME"), 0.125)
            self.assertIsNone(sample.metric(1, "usage", optional=True))
            with self.assertRaises(ValueError):
                sample.metric(1, "usage")
        with patch.object(sample, "metric_data", side_effect=HTTPError("url", 404, "missing", {}, None)):
            self.assertIsNone(sample.metric(1, "missing", optional=True))

    def test_cgroup_cpu_and_missing(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "cpu.stat"
            path.write_text("usage_usec 1234567\nuser_usec 123\n")
            self.assertEqual(sample.cgroup_cpu_seconds(path), 1.234567)
            self.assertIsNone(sample.cgroup_cpu_seconds(path.with_name("missing")))
            self.assertIsNone(sample.cgroup_cpu_seconds(None))
            with patch.object(sample, "process_stat", return_value=(0, 0, 10)):
                self.assertEqual(sample.pg_cpu_seconds(path, 123, 10), 1.234567)
                self.assertIsNone(sample.pg_cpu_seconds(path, 123, 9))
            self.assertIsNone(sample.pg_cpu_seconds(path, 123, None))

    def test_verifier_optional_and_cumulative(self):
        rows = []
        for i in (1, 2):
            row = {"utc": "2026-01-01T00:00:00+00:00", "elapsed_s": i,
                   "wal_bytes_since_start": i, "old_gen_used_bytes": "",
                   "hikari_active": 0, "hikari_pending": 0,
                   "hikari_usage_count": i, "hikari_usage_total_seconds": i / 10,
                   "pg_container_cpu_seconds_total": "", "jvm_allocated_bytes_total": ""}
            for name in ("tmp_fs", "jvm_tmp", "work"):
                row[f"{name}_used_bytes"] = row[f"{name}_peak_bytes"] = i
            rows.append(row)
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "metrics.csv"
            def write_rows():
                with path.open("w", newline="") as out:
                    writer = csv.DictWriter(out, fieldnames=rows[0])
                    writer.writeheader()
                    writer.writerows(rows)
            write_rows()
            self.assertEqual(verify.check_metrics(path), 2)
            rows[1]["hikari_usage_count"] = 0
            write_rows()
            with self.assertRaises(ValueError):
                verify.check_metrics(path)


if __name__ == "__main__":
    unittest.main()
