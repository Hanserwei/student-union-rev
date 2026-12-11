"""检查会破坏对照意义的配置变动，具体运行结果由归档逐项核对。"""
from collections import Counter
import os
from pathlib import Path
import signal
import tempfile
import unittest

import matrix


class MatrixTests(unittest.TestCase):
    def test_cases_and_export_gradients(self):
        configs = list(matrix.cases())
        self.assertEqual(len(configs), len({c['id'] for c in configs}))
        self.assertEqual(Counter(c['group'] for c in configs),
                         {'A': 10, 'B': 4, 'C': 13, 'D': 11, 'E': 2, 'F1': 12, 'F2': 4, 'F3': 4})
        actual = {(c['seed_rows'], c['jobs'][0]['format']) for c in configs if c['group'] == 'A'}
        self.assertEqual(actual, {(size, fmt) for size in (10000, 100000, 500000, 1000000, 2000000)
                                  for fmt in ('XLSX', 'CSV')})

    def test_gc_is_the_only_treatment_within_each_f_workload(self):
        for group, kinds in [('F1', ['export']), ('F1', ['import']), ('F1', ['export', 'import']),
                             ('F2', ['export']), ('F3', ['export', 'export'])]:
            runs = [c for c in matrix.cases() if c['group'] == group and [j['kind'] for j in c['jobs']] == kinds]
            self.assertEqual({c['gc'] for c in runs}, set(matrix.GC))
            reference = {k: v for k, v in runs[0].items() if k not in ('id', 'gc')}
            for c in runs:
                self.assertEqual({k: v for k, v in c.items() if k not in ('id', 'gc')}, reference)
                self.assertEqual((c['fetch_size'], c['batch_size'], c['read_strategy'], c['write_strategy']),
                                 (2000, 2000, 'KEYSET', 'PG_UNNEST'))

    def test_mixed_inputs_are_disjoint_and_equal_between_treatments(self):
        open_case, limited = [c for c in matrix.cases() if c['group'] == 'E']
        self.assertEqual(open_case['jobs'], limited['jobs'])
        imports = [j for j in limited['jobs'] if j['kind'] == 'import']
        self.assertEqual([(j['rows'], j['day_offset']) for j in imports], [(500000, 0), (500000, 7)])
        self.assertEqual((open_case['export_concurrency'], open_case['import_concurrency']), (4, 4))
        self.assertEqual((limited['export_concurrency'], limited['import_concurrency']), (2, 1))

    def test_interrupt_is_delivered_after_ownership_is_recorded(self):
        received = []
        old = signal.signal(signal.SIGTERM, lambda *_: received.append('stop'))
        try:
            with matrix.defer_interrupt():
                os.kill(os.getpid(), signal.SIGTERM)
                received.append('owned')
            self.assertEqual(received, ['owned', 'stop'])
        finally:
            signal.signal(signal.SIGTERM, old)

    def test_interrupted_command_reaps_the_child_process_group(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            child = 'trap "touch stopped; exit 0" TERM; touch ready; while :; do sleep 2; done'
            command = ['bash', '-c', 'trap "wait; exit 0" TERM; bash -c "$1" & wait', 'parent', child]
            with self.assertRaisesRegex(RuntimeError, 'interrupt'):
                with matrix.process(command, directory / 'log', None, cwd=directory) as proc:
                    matrix.wait_ready(proc, (directory / 'ready').exists, 5, '测试子进程')
                    raise RuntimeError('interrupt')
            self.assertTrue((directory / 'stopped').exists())
