#!/usr/bin/env python3
"""用 Matplotlib 从 D 的逐秒观测及 F3 的实际请求重建两张图。"""
import argparse
import csv
import json
from pathlib import Path

import matplotlib
matplotlib.use('Agg')
from matplotlib import pyplot as plt

from summarize import timestamp


def load(path):
    return json.loads(path.read_text())


def heap_plot(root, directories):
    runs = []
    for directory, spec in directories:
        job = spec['jobs'][0]
        if spec['group'] == 'D' and job['kind'] in ('export', 'import'):
            runs.append((job['kind'], job['rows'], directory))
    assert len(runs) == 4, 'D 需要两个导出和两个导入的完整测量'
    fig, axes = plt.subplots(2, 2, figsize=(9, 5.7), sharey=True, layout='constrained')
    for ax, (kind, rows, directory) in zip(axes.flat, sorted(runs), strict=True):
        window = load(directory / 'window.json')
        start, end = timestamp(window['start']), timestamp(window['end'])
        points = []
        with (directory / 'run/metrics.csv').open(newline='') as stream:
            for sample in csv.DictReader(stream):
                t = timestamp(sample['utc'])
                if start <= t <= end:
                    points.append(((t - start).total_seconds(), int(float(sample['heap_used_bytes'])) / 2**20))
        if not points:
            raise ValueError(f'{directory}: 工作窗口内没有堆采样')
        x, y = zip(*points)
        ax.scatter(x, y, s=13, color='#166479' if kind == 'export' else '#9c4f2d')
        ax.set(title=f'{kind.capitalize()}  /  {rows:,} rows', ylim=(0, 512), xlabel='Elapsed workload time (s)')
        ax.grid(axis='y', alpha=.25)
    for ax in axes[:, 0]:
        ax.set_ylabel('Used JVM heap (MiB)')
    fig.suptitle('D  |  Observed heap in the 512 MiB G1 runs')
    fig.savefig(root / 'd-heap.png', dpi=170)
    plt.close(fig)


def latency_plot(root, directories):
    colors = {'G1': '#165f80', 'PARALLEL': '#bc571f', 'ZGC': '#187751', 'GEN_SHENANDOAH': '#774ea0'}
    fig, ax = plt.subplots(figsize=(7.4, 4.7), layout='constrained')
    observed = set()
    for directory, spec in directories:
        if spec['group'] != 'F3':
            continue
        gc = spec['gc']
        throughput = load(directory / 'summary.json')['job_metrics']['window_rows_per_second']
        p99 = load(directory / 'online.json')['latency_ms']['p99']
        if throughput is None or p99 is None or gc in observed:
            raise ValueError(f'{directory}: 吞吐或延迟数据缺失或重复')
        observed.add(gc)
        name = load(directory / 'run/run.json')['gc_name']
        ax.scatter(throughput, p99, s=70, color=colors[gc], label=name, zorder=3)
    assert observed == set(colors), 'F3 需要四种 GC 的真实观测'
    ax.set(xlabel='Combined export throughput (rows/s, wall clock)', ylabel='Online request P99 (ms)',
           title='F3  |  Two concurrent exports with a 30 RPS audit query')
    ax.ticklabel_format(style='plain', axis='x', useOffset=False)
    ax.margins(x=.20, y=.25)
    ax.grid(alpha=.25)
    ax.legend(loc='upper left', bbox_to_anchor=(1, 1), frameon=False)
    fig.savefig(root / 'f3-throughput-latency.png', dpi=170)
    plt.close(fig)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    root = parser.parse_args().archive
    directories = [(p.parent, load(p)) for p in sorted((root / 'raw').glob('*/case.json'))]
    heap_plot(root, directories)
    latency_plot(root, directories)
