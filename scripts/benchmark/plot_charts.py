#!/usr/bin/env python3
"""从 docs/benchmarks/fesod-import-export/raw/ 的真实压测归档生成 6 张高清（300 DPI）复现图表。

用法：
    python3 scripts/benchmark/plot_charts.py [archive_dir] [--output output_dir]

默认读取 docs/benchmarks/fesod-import-export/raw/，输出至 docs/benchmarks/fesod-import-export/charts/。
"""

from __future__ import annotations

import argparse
import csv
import json
from datetime import datetime
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib import font_manager
from matplotlib.ticker import FuncFormatter
import numpy as np

MIB = 1024 * 1024

# 克制、色盲友好的工程级配色
PALETTE = {
    "blue": "#1B6B93",
    "terracotta": "#C85A32",
    "emerald": "#1F8A70",
    "purple": "#6D4C9F",
    "slate": "#475569",
    "muted": "#64748B",
    "light_grid": "#E2E8F0",
    "crimson": "#B91C1C",
    "amber": "#D97706",
    "soft_blue": "#7FB3CE",
    "soft_terracotta": "#E5A087",
    "soft_emerald": "#7AC4B2",
    "soft_purple": "#AE96CF",
}

GC_ORDER = ["G1", "PARALLEL", "ZGC", "GEN_SHENANDOAH"]
GC_LABELS = {
    "G1": "G1GC",
    "PARALLEL": "ParallelGC",
    "ZGC": "分代 ZGC",
    "GEN_SHENANDOAH": "分代 Shenandoah",
}
GC_COLORS = {
    "G1": PALETTE["blue"],
    "PARALLEL": PALETTE["terracotta"],
    "ZGC": PALETTE["emerald"],
    "GEN_SHENANDOAH": PALETTE["purple"],
}
GC_SOFT_COLORS = {
    "G1": PALETTE["soft_blue"],
    "PARALLEL": PALETTE["soft_terracotta"],
    "ZGC": PALETTE["soft_emerald"],
    "GEN_SHENANDOAH": PALETTE["soft_purple"],
}


def configure_style() -> str:
    """配置全局中文无衬线字体与克制清爽的出版级样式。"""
    candidates = [
        "Noto Sans CJK SC",
        "Source Han Sans SC",
        "WenQuanYi Micro Hei",
        "PingFang SC",
        "Microsoft YaHei",
        "SimHei",
    ]
    installed = {f.name for f in font_manager.fontManager.ttflist}
    chosen = next((name for name in candidates if name in installed), "DejaVu Sans")

    plt.rcParams.update(
        {
            "font.family": "sans-serif",
            "font.sans-serif": [chosen, "DejaVu Sans"],
            "axes.unicode_minus": False,
            "figure.facecolor": "#FFFFFF",
            "axes.facecolor": "#FFFFFF",
            "axes.edgecolor": "#94A3B8",
            "axes.linewidth": 0.85,
            "axes.spines.top": False,
            "axes.spines.right": False,
            "axes.titlesize": 11.5,
            "axes.titleweight": "bold",
            "axes.titlepad": 10,
            "axes.labelsize": 9.8,
            "axes.labelcolor": "#1E293B",
            "xtick.color": "#334155",
            "ytick.color": "#334155",
            "xtick.labelsize": 9.0,
            "ytick.labelsize": 9.0,
            "legend.fontsize": 8.8,
            "legend.frameon": False,
            "grid.color": PALETTE["light_grid"],
            "grid.linewidth": 0.75,
            "grid.linestyle": "--",
            "savefig.dpi": 300,
            "savefig.facecolor": "#FFFFFF",
        }
    )
    return chosen


def load_json(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def parse_utc(text: str) -> datetime:
    return datetime.fromisoformat(text.replace("Z", "+00:00"))


def load_window_metrics(case_dir: Path) -> tuple[list[float], list[float], list[float], list[float]]:
    """读取业务窗口内的逐秒采样：相对秒数、Heap MiB、Old Gen MiB、OS RSS MiB。"""
    window = load_json(case_dir / "window.json")
    start = parse_utc(window["start"])
    end = parse_utc(window["end"])
    times: list[float] = []
    heaps: list[float] = []
    olds: list[float] = []
    rsses: list[float] = []
    with (case_dir / "run" / "metrics.csv").open(encoding="utf-8", newline="") as stream:
        for row in csv.DictReader(stream):
            ts = parse_utc(row["utc"])
            if start <= ts <= end:
                times.append((ts - start).total_seconds())
                heaps.append(float(row["heap_used_bytes"]) / MIB)
                old_val = row.get("old_gen_used_bytes", "").strip()
                olds.append(float(old_val) / MIB if old_val else float("nan"))
                rsses.append(float(row["process_rss_bytes"]) / MIB)
    if not times:
        raise ValueError(f"{case_dir} 业务窗口内缺少 metrics.csv 采样")
    return times, heaps, olds, rsses


def load_legacy_heap(case_dir: Path) -> tuple[list[float], list[float]]:
    """读取传统全量导出工具的 jstat 堆采样序列。"""
    times: list[float] = []
    heaps: list[float] = []
    with (case_dir / "run" / "heap.csv").open(encoding="utf-8", newline="") as stream:
        for row in csv.DictReader(stream):
            times.append(float(row["elapsed_seconds"]))
            heaps.append(float(row["heap_used_bytes"]) / MIB)
    return times, heaps


def load_online_latencies(case_dir: Path) -> np.ndarray:
    """读取业务窗口内所有在线请求的 HTTP 延迟（ms）。"""
    window = load_json(case_dir / "window.json")
    start_s = 0.0
    end_s = (parse_utc(window["end"]) - parse_utc(window["start"])).total_seconds()
    latencies: list[float] = []
    with (case_dir / "online.csv").open(encoding="utf-8", newline="") as stream:
        for row in csv.DictReader(stream):
            sched = float(row["scheduled_s"])
            if start_s <= sched <= end_s:
                latencies.append(float(row["latency_ms"]))
    return np.array(latencies, dtype=float)


def save_fig(fig: plt.Figure, out_path: Path) -> None:
    out_path.parent.mkdir(parents=True, exist_ok=True)
    fig.savefig(out_path, dpi=300, bbox_inches="tight", pad_inches=0.18)
    plt.close(fig)


# ---------------------------------------------------------------------------
# 图 1：实验 A 导出梯度耗时与吞吐对比图
# ---------------------------------------------------------------------------
def plot_01_export_scaling(raw_dir: Path, out_dir: Path) -> None:
    scales = [10_000, 100_000, 500_000, 1_000_000, 2_000_000]
    labels = ["1万", "10万", "50万", "100万", "200万"]

    csv_dur, xlsx_dur = [], []
    csv_rps, xlsx_rps = [], []
    xlsx_sheets: list[int] = []
    csv_ttfb, xlsx_ttfb = [], []

    for rows in scales:
        tag = f"{rows:07d}"
        s_csv = load_json(raw_dir / f"a-{tag}-csv" / "summary.json")
        v_csv = load_json(raw_dir / f"a-{tag}-csv" / "verification.json")
        s_xlsx = load_json(raw_dir / f"a-{tag}-xlsx" / "summary.json")
        v_xlsx = load_json(raw_dir / f"a-{tag}-xlsx" / "verification.json")

        csv_dur.append(s_csv["jobs"]["export"]["durationMs"] / 1000.0)
        xlsx_dur.append(s_xlsx["jobs"]["export"]["durationMs"] / 1000.0)
        csv_rps.append(s_csv["job_metrics"]["jobs"]["export"]["rows_per_second"] / 10_000.0)
        xlsx_rps.append(s_xlsx["job_metrics"]["jobs"]["export"]["rows_per_second"] / 10_000.0)
        xlsx_sheets.append(int(v_xlsx["export"]["sheets"]))
        csv_ttfb.append(v_csv["export"]["ttfb_seconds"] * 1000.0)
        xlsx_ttfb.append(v_xlsx["export"]["ttfb_seconds"] * 1000.0)

    x = np.arange(len(scales))
    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(12.6, 5.2), gridspec_kw={"wspace": 0.24})

    # 左图：导出耗时（秒）
    ax1.plot(
        x,
        csv_dur,
        marker="o",
        linewidth=2.3,
        markersize=7,
        color=PALETTE["blue"],
        label="流式 CSV",
        zorder=4,
    )
    ax1.plot(
        x,
        xlsx_dur,
        marker="s",
        linewidth=2.3,
        markersize=7,
        color=PALETTE["terracotta"],
        label="Fesod 流式 XLSX",
        zorder=4,
    )

    # 标注多 Sheet 切分阈值线（500,000 行含表头 => 499,999 数据行/表）
    ax1.axvline(1.75, color=PALETTE["amber"], linestyle=":", linewidth=1.35, zorder=2)
    ax1.text(
        1.82,
        36.0,
        "多 Sheet 自动切分\n(50万行/表含表头)",
        fontsize=8.3,
        color="#92400E",
        bbox={"boxstyle": "round,pad=0.3", "facecolor": "#FEF3C7", "edgecolor": "#F59E0B", "alpha": 0.9},
    )

    for xi, (cd, xd, sh) in enumerate(zip(csv_dur, xlsx_dur, xlsx_sheets)):
        c_offset = -15 if xi >= 2 else -13
        c_xoff = 6 if xi == 4 else 0
        ax1.annotate(
            f"{cd:.2f}s",
            (xi, cd),
            textcoords="offset points",
            xytext=(c_xoff, c_offset),
            ha="center",
            fontsize=8.3,
            color=PALETTE["blue"],
            fontweight="bold",
        )
        sheet_tag = f"{xd:.2f}s\n({sh} Sheet)" if sh > 1 else f"{xd:.2f}s ({sh}S)"
        if xi == 0:
            x_off, y_off = 12, 9
        elif xi == 1:
            x_off, y_off = -2, 10
        elif xi == 2:
            x_off, y_off = -16, 10
        elif xi == 3:
            x_off, y_off = -22, 10
        else:
            x_off, y_off = -14, 9
        ax1.annotate(
            sheet_tag,
            (xi, xd),
            textcoords="offset points",
            xytext=(x_off, y_off),
            ha="center",
            fontsize=8.1,
            color=PALETTE["terracotta"],
            fontweight="bold",
        )

    ax1.set_xticks(x, labels)
    ax1.set_xlabel("导出数据规模（审计记录行数）")
    ax1.set_ylabel("后台导出任务耗时（秒）")
    ax1.set_title("A1 · 导出耗时随数据规模线性增长")
    ax1.set_ylim(-2.5, 50.0)
    ax1.grid(axis="y")
    ax1.legend(loc="upper left")

    # 右图：吞吐率（万行/秒）
    w = 0.35
    bars_csv = ax2.bar(x - w / 2, csv_rps, width=w, color=PALETTE["blue"], label="流式 CSV", zorder=3)
    bars_xlsx = ax2.bar(x + w / 2, xlsx_rps, width=w, color=PALETTE["terracotta"], label="Fesod 流式 XLSX", zorder=3)

    for b in bars_csv:
        h = b.get_height()
        ax2.text(
            b.get_x() + b.get_width() / 2,
            h + 0.6,
            f"{h:.1f}",
            ha="center",
            va="bottom",
            fontsize=8.1,
            color=PALETTE["blue"],
            fontweight="bold",
        )
    for b in bars_xlsx:
        h = b.get_height()
        ax2.text(
            b.get_x() + b.get_width() / 2,
            h + 0.6,
            f"{h:.1f}",
            ha="center",
            va="bottom",
            fontsize=8.1,
            color=PALETTE["terracotta"],
            fontweight="bold",
        )

    ax2.set_xticks(x, labels)
    ax2.set_xlabel("导出数据规模（审计记录行数）")
    ax2.set_ylabel("导出吞吐率（万行/秒）")
    ax2.set_title("A2 · 吞吐率对比（CSV vs Fesod XLSX）")
    ax2.set_ylim(0, 38.0)
    ax2.grid(axis="y")
    ax2.legend(loc="upper right")

    # 补充下载 TTFB 实证卡片
    ttfb_note = (
        f"独立文件下载首字节耗时 (curl TTFB)\n"
        f"• 200万行 CSV (398.6 MiB): {csv_ttfb[-1]:.2f} ms\n"
        f"• 200万行 XLSX (207.2 MiB): {xlsx_ttfb[-1]:.2f} ms\n"
        f"• 全梯度范围: {min(csv_ttfb + xlsx_ttfb):.2f} ~ {max(csv_ttfb + xlsx_ttfb):.2f} ms"
    )
    ax2.text(
        0.97,
        0.64,
        ttfb_note,
        transform=ax2.transAxes,
        ha="right",
        va="top",
        fontsize=8.1,
        color="#1E293B",
        bbox={"boxstyle": "round,pad=0.45", "facecolor": "#F8FAFC", "edgecolor": "#CBD5E1"},
    )

    fig.suptitle(
        "实验 A：1 万 ~ 200 万行审计日志异步导出梯度实测（G1GC · 1 GiB 堆 · KEYSET · fetch=2000）",
        fontsize=12.8,
        fontweight="bold",
        y=1.02,
    )
    save_fig(fig, out_dir / "01-export-scaling.png")


# ---------------------------------------------------------------------------
# 图 2：实验 D 512 MiB 堆内存下 Fesod 流式 Heap / RSS 锯齿图与传统 OOM 对比
# ---------------------------------------------------------------------------
def plot_02_low_heap_512m(raw_dir: Path, out_dir: Path) -> None:
    exp_t, exp_heap, exp_old, exp_rss = load_window_metrics(raw_dir / "d-export-2000000")
    imp_t, imp_heap, imp_old, imp_rss = load_window_metrics(raw_dir / "d-import-1000000")
    leg5_t, leg5_heap = load_legacy_heap(raw_dir / "d-legacy-0050000")
    leg4_t, leg4_heap = load_legacy_heap(raw_dir / "d-legacy-0040000")

    s_exp = load_json(raw_dir / "d-export-2000000" / "summary.json")
    s_imp = load_json(raw_dir / "d-import-1000000" / "summary.json")

    fig, axes = plt.subplots(
        2,
        2,
        figsize=(13.4, 7.6),
        gridspec_kw={"height_ratios": [2.0, 1.0], "hspace": 0.16, "wspace": 0.14},
        sharex="col",
    )
    fig.subplots_adjust(top=0.79)
    ax_eh, ax_ih = axes[0]
    ax_er, ax_ir = axes[1]

    # --- 左上：200万行 XLSX 导出 Heap 锯齿 + 传统 5万行 OOM 曲线 ---
    l_lim = ax_eh.axhline(512, color=PALETTE["crimson"], linestyle="--", linewidth=1.25, label="-Xmx 512 MiB 硬上限", zorder=2)
    l_exp, = ax_eh.plot(exp_t, exp_heap, color=PALETTE["blue"], linewidth=1.9, marker="o", markersize=3.2, label="Fesod 200万导出 · Heap", zorder=4)
    ax_eh.fill_between(exp_t, exp_old, exp_heap, color=PALETTE["blue"], alpha=0.10, zorder=3)
    l_old, = ax_eh.plot(exp_t, exp_old, color=PALETTE["emerald"], linewidth=1.6, linestyle="-.", label="Fesod · Old Gen", zorder=4)

    # 叠加传统全量 POI 5万行 OOM 崩溃轨迹与 4万行完成对照
    l_leg4, = ax_eh.plot(leg4_t, leg4_heap, color=PALETTE["amber"], linewidth=1.7, linestyle=":", label="传统 POI 4万行 (极限完成)", zorder=4)
    l_leg5, = ax_eh.plot(leg5_t, leg5_heap, color=PALETTE["crimson"], linewidth=2.1, marker="^", markersize=4.5, label="传统 POI 5万行 (序列化 OOM)", zorder=5)
    ax_eh.scatter([leg5_t[-1]], [leg5_heap[-1]], color=PALETTE["crimson"], marker="X", s=110, zorder=6)
    ax_eh.annotate(
        f"传统 POI 5万行 OOM 崩溃! (t={leg5_t[-1]:.0f}s, Heap={leg5_heap[-1]:.1f} MiB)\n"
        f"• 4万行: 完整写出 (峰值 503.4 MiB)   • 10万行: 建表 52,050 行 OOM\n"
        f"• 200万行: 读入 List 741,072 行 OOM",
        xy=(leg5_t[-1], leg5_heap[-1]),
        xytext=(9.0, 526),
        fontsize=7.9,
        color="#7F1D1D",
        bbox={"boxstyle": "round,pad=0.38", "facecolor": "#FEF2F2", "edgecolor": "#EF4444", "alpha": 0.96},
        arrowprops={"arrowstyle": "->", "color": PALETTE["crimson"], "lw": 1.3, "connectionstyle": "arc3,rad=0.12"},
        zorder=7,
    )

    exp_dur = s_exp["jobs"]["export"]["durationMs"] / 1000.0
    ax_eh.text(
        0.50,
        0.05,
        f"Fesod 200万行 XLSX 导出成功 ({exp_dur:.2f}s) · Heap 峰值 {max(exp_heap):.1f} MiB · Old Gen 稳态 ≤ {max(exp_old):.1f} MiB",
        transform=ax_eh.transAxes,
        ha="center",
        va="bottom",
        fontsize=8.2,
        color="#0F172A",
        bbox={"boxstyle": "round,pad=0.36", "facecolor": "#F0F9FF", "edgecolor": "#7DD3FC"},
    )
    ax_eh.set_ylim(0, 640)
    ax_eh.set_ylabel("JVM 堆内存占用（MiB）")
    ax_eh.set_title("D1 · 512 MiB 堆：Fesod 200 万行导出 vs 传统全量 POI")
    ax_eh.grid(True)

    # --- 右上：100万行 XLSX 导入 Heap 锯齿 ---
    ax_ih.axhline(512, color=PALETTE["crimson"], linestyle="--", linewidth=1.25, zorder=2)
    l_imp, = ax_ih.plot(imp_t, imp_heap, color=PALETTE["terracotta"], linewidth=1.9, marker="o", markersize=3.8, label="Fesod 100万导入 · Heap", zorder=4)
    ax_ih.fill_between(imp_t, imp_old, imp_heap, color=PALETTE["terracotta"], alpha=0.12, zorder=3)
    ax_ih.plot(imp_t, imp_old, color=PALETTE["emerald"], linewidth=1.6, linestyle="-.", zorder=4)

    imp_dur = s_imp["jobs"]["import"]["durationMs"] / 1000.0
    ax_ih.text(
        0.50,
        0.05,
        f"Fesod 100万行导入成功 ({imp_dur:.2f}s · 含 2万行错误回执) · Heap 峰值 {max(imp_heap):.1f} MiB · Old Gen ≤ {max(imp_old):.1f} MiB",
        transform=ax_ih.transAxes,
        ha="center",
        va="bottom",
        fontsize=8.1,
        color="#0F172A",
        bbox={"boxstyle": "round,pad=0.36", "facecolor": "#FFF7ED", "edgecolor": "#FDBA74"},
    )
    ax_ih.set_ylim(0, 640)
    ax_ih.set_title("D2 · 512 MiB 堆：Fesod 100 万行流式导入（PG_UNNEST）")
    ax_ih.grid(True)

    fig.legend(
        handles=[l_lim, l_exp, l_imp, l_old, l_leg4, l_leg5],
        loc="upper center",
        bbox_to_anchor=(0.5, 0.935),
        ncol=3,
        frameon=False,
        fontsize=8.7,
        columnspacing=1.6,
    )

    # --- 左下：200万行导出 OS RSS ---
    ax_er.plot(exp_t, exp_rss, color=PALETTE["slate"], linewidth=1.9, label="OS RSS 驻留内存")
    ax_er.fill_between(exp_t, 800, exp_rss, color=PALETTE["slate"], alpha=0.08)
    ax_er.text(
        0.98,
        0.15,
        f"RSS 峰值: {max(exp_rss):.1f} MiB（含堆外页 / Metaspace / CodeCache，全程平稳无泄漏）",
        transform=ax_er.transAxes,
        ha="right",
        va="bottom",
        fontsize=8.1,
        color=PALETTE["slate"],
    )
    ax_er.set_ylim(850, 1320)
    ax_er.set_xlabel("业务窗口经过时间（秒）")
    ax_er.set_ylabel("OS RSS（MiB）")
    ax_er.grid(True)

    # --- 右下：100万行导入 OS RSS ---
    ax_ir.plot(imp_t, imp_rss, color=PALETTE["slate"], linewidth=1.9, label="OS RSS 驻留内存")
    ax_ir.fill_between(imp_t, 800, imp_rss, color=PALETTE["slate"], alpha=0.08)
    ax_ir.text(
        0.98,
        0.15,
        f"RSS 峰值: {max(imp_rss):.1f} MiB（FileSharedStrings 磁盘索引规避共享串堆膨胀）",
        transform=ax_ir.transAxes,
        ha="right",
        va="bottom",
        fontsize=8.1,
        color=PALETTE["slate"],
    )
    ax_ir.set_ylim(850, 1320)
    ax_ir.set_xlabel("业务窗口经过时间（秒）")
    ax_ir.grid(True)

    fig.suptitle(
        "实验 D：512 MiB 小堆极限压测 —— Fesod 流式锯齿平稳完赛 vs 传统 POI 5 万行 OOM 崩溃（G1GC）",
        fontsize=12.6,
        fontweight="bold",
        y=0.985,
    )
    save_fig(fig, out_dir / "02-low-heap-512m.png")


# ---------------------------------------------------------------------------
# 图 3：实验 C 导入写入策略吞吐对比图
# ---------------------------------------------------------------------------
def plot_03_import_strategies(raw_dir: Path, out_dir: Path) -> None:
    s_sync = load_json(raw_dir / "c-sync-10000" / "summary.json")
    sync_rps = s_sync["job_metrics"]["jobs"]["sync"]["rows_per_second"]

    scales = [100_000, 500_000, 1_000_000]
    scale_labels = ["10万行", "50万行", "100万行"]
    configs = [
        ("jdbc_batch", 1000, "JDBC_BATCH (1000)", PALETTE["soft_blue"]),
        ("jdbc_batch", 3000, "JDBC_BATCH (3000)", PALETTE["blue"]),
        ("pg_unnest", 1000, "PG_UNNEST (1000)", PALETTE["soft_emerald"]),
        ("pg_unnest", 3000, "PG_UNNEST (3000)", PALETTE["emerald"]),
    ]

    matrix: dict[tuple[str, int], list[float]] = {}
    dur_1m: dict[tuple[str, int], float] = {}
    for strat, bsize, _, _ in configs:
        vals = []
        for rows in scales:
            s = load_json(raw_dir / f"c-{rows:07d}-{strat}-{bsize}" / "summary.json")
            j = s["job_metrics"]["jobs"]["import"]
            vals.append(j["rows_per_second"])
            if rows == 1_000_000:
                dur_1m[(strat, bsize)] = j["duration_ms"] / 1000.0
        matrix[(strat, bsize)] = vals

    fig, (ax1, ax2) = plt.subplots(
        1, 2, figsize=(13.0, 5.2), gridspec_kw={"width_ratios": [1.05, 1.85], "wspace": 0.24}
    )

    # 左图：对数坐标总览（同步逐条基线 vs 百万行异步批写）
    left_names = [
        "同步逐条\nHTTP 基线\n(1万行)",
        "JDBC_BATCH\nbatch=1000\n(100万行)",
        "JDBC_BATCH\nbatch=3000\n(100万行)",
        "PG_UNNEST\nbatch=1000\n(100万行)",
        "PG_UNNEST\nbatch=3000\n(100万行)",
    ]
    left_vals = [
        sync_rps,
        matrix[("jdbc_batch", 1000)][-1],
        matrix[("jdbc_batch", 3000)][-1],
        matrix[("pg_unnest", 1000)][-1],
        matrix[("pg_unnest", 3000)][-1],
    ]
    left_colors = [
        PALETTE["crimson"],
        PALETTE["soft_blue"],
        PALETTE["blue"],
        PALETTE["soft_emerald"],
        PALETTE["emerald"],
    ]

    y_pos = np.arange(len(left_names))
    bars_l = ax1.barh(y_pos, left_vals, height=0.58, color=left_colors, zorder=3)
    ax1.set_xscale("log")
    ax1.set_xlim(100, 320_000)
    ax1.set_yticks(y_pos, left_names, fontsize=8.4)
    ax1.invert_yaxis()
    ax1.set_xlabel("导入吞吐率（行/秒，对数坐标）")
    ax1.set_title("C1 · 数量级跨越：同步逐条 vs 异步批写")
    ax1.grid(axis="x", which="major")

    for idx, (b, v) in enumerate(zip(bars_l, left_vals)):
        ratio = v / sync_rps
        tag = f" {v:,.0f} 行/s" if idx == 0 else f" {v:,.0f} 行/s ({ratio:.0f}×)"
        ax1.text(
            v * 1.12,
            b.get_y() + b.get_height() / 2,
            tag,
            va="center",
            ha="left",
            fontsize=8.2,
            fontweight="bold",
            color="#0F172A" if idx > 0 else PALETTE["crimson"],
        )

    # 右图：10万 / 50万 / 100万行下四种批量配置分组柱状图（线性坐标）
    x = np.arange(len(scales))
    w = 0.19
    offsets = [-1.5 * w, -0.5 * w, 0.5 * w, 1.5 * w]

    for (strat, bsize, label, color), off in zip(configs, offsets):
        vals_w = [v / 10_000.0 for v in matrix[(strat, bsize)]]
        bars = ax2.bar(x + off, vals_w, width=w, color=color, label=label, zorder=3)
        for b, vw in zip(bars, vals_w):
            ax2.text(
                b.get_x() + b.get_width() / 2,
                vw + 0.12,
                f"{vw:.2f}",
                ha="center",
                va="bottom",
                fontsize=7.8,
                fontweight="bold",
                color="#1E293B",
            )

    ax2.set_xticks(x, scale_labels)
    ax2.set_xlabel("导入 XLSX 规模（均含 2% 脏行校验与逐行错误回执生成）")
    ax2.set_ylabel("导入吞吐率（万行/秒）")
    ax2.set_title("C2 · JDBC_BATCH vs PG_UNNEST 梯度吞吐对比")
    ax2.set_ylim(0, 9.2)
    ax2.grid(axis="y")
    ax2.legend(loc="upper left", ncol=2, fontsize=8.3)

    gain_vs_jdbc3k = (matrix[("pg_unnest", 3000)][-1] / matrix[("jdbc_batch", 3000)][-1] - 1) * 100
    note = (
        f"100 万行实测（98万入库 + 2万回执）：\n"
        f"• PG_UNNEST / 3000 用时 {dur_1m[('pg_unnest', 3000)]:.2f}s（较 JDBC_BATCH / 3000 快 {gain_vs_jdbc3k:.1f}%）\n"
        f"• 批次 1000 → 3000 减少往返，WAL 基本持平（325.9 vs 327.2 MiB）"
    )
    ax2.text(
        0.02,
        0.84,
        note,
        transform=ax2.transAxes,
        ha="left",
        va="top",
        fontsize=7.9,
        color="#0F172A",
        bbox={"boxstyle": "round,pad=0.38", "facecolor": "#F0FDF4", "edgecolor": "#86EFAC"},
    )

    fig.suptitle(
        "实验 C：发言统计样本导入写入策略实测（G1GC · 1 GiB 堆 · 10 万会员 · PostgreSQL 19）",
        fontsize=12.6,
        fontweight="bold",
        y=1.02,
    )
    save_fig(fig, out_dir / "03-import-strategies.png")


# ---------------------------------------------------------------------------
# 图 4：实验 E 混合负载下“无背压 vs 有背压”在线业务延迟对比图
# ---------------------------------------------------------------------------
def plot_04_mixed_load_backpressure(raw_dir: Path, out_dir: Path) -> None:
    o_open = load_json(raw_dir / "e-open" / "online.json")
    o_lim = load_json(raw_dir / "e-limited" / "online.json")
    s_open = load_json(raw_dir / "e-open" / "summary.json")
    s_lim = load_json(raw_dir / "e-limited" / "summary.json")

    lat_open = load_online_latencies(raw_dir / "e-open")
    lat_lim = load_online_latencies(raw_dir / "e-limited")

    fig, (ax1, ax2) = plt.subplots(
        1, 2, figsize=(12.6, 5.2), gridspec_kw={"width_ratios": [1.2, 1.0], "wspace": 0.24}
    )

    # 左图：P50 / P95 / P99 / Max 分组柱状图
    metrics = [("p50", "P50"), ("p95", "P95"), ("p99", "P99"), ("max", "Max")]
    vals_open = [o_open["latency_ms"][k] for k, _ in metrics]
    vals_lim = [o_lim["latency_ms"][k] for k, _ in metrics]

    x = np.arange(len(metrics))
    w = 0.34
    b1 = ax1.bar(x - w / 2, vals_open, width=w, color=PALETTE["terracotta"], label="无背压（4 导出 / 4 导入槽）", zorder=3)
    b2 = ax1.bar(x + w / 2, vals_lim, width=w, color=PALETTE["emerald"], label="开启背压（2 导出 / 1 导入槽）", zorder=3)

    for idx, (bo, bl, vo, vl) in enumerate(zip(b1, b2, vals_open, vals_lim)):
        ax1.text(bo.get_x() + bo.get_width() / 2, vo + 0.6, f"{vo:.2f}", ha="center", va="bottom", fontsize=8.3, fontweight="bold", color=PALETTE["terracotta"])
        ax1.text(bl.get_x() + bl.get_width() / 2, vl + 0.6, f"{vl:.2f}", ha="center", va="bottom", fontsize=8.3, fontweight="bold", color=PALETTE["emerald"])
        diff_pct = (vl / vo - 1.0) * 100.0
        ax1.text(
            x[idx],
            max(vo, vl) + 3.4,
            f"{diff_pct:.1f}%",
            ha="center",
            va="bottom",
            fontsize=8.2,
            fontweight="bold",
            color="#065F46",
            bbox={"boxstyle": "round,pad=0.18", "facecolor": "#ECFDF5", "edgecolor": "#6EE7B7"},
        )

    ax1.set_xticks(x, [lbl for _, lbl in metrics])
    ax1.set_xlabel("在线审计分页接口 HTTP 延迟分位（30 RPS 开环压测）")
    ax1.set_ylabel("响应延迟（ms）")
    ax1.set_title("E1 · 在线业务延迟分位对比（零错误）")
    ax1.set_ylim(0, 50.5)
    ax1.grid(axis="y")
    ax1.legend(loc="upper left")

    # 右图：在线请求经验 CDF 曲线 + 资源权衡注释框
    so = np.sort(lat_open)
    sl = np.sort(lat_lim)
    yo = np.arange(1, len(so) + 1) / len(so) * 100.0
    yl = np.arange(1, len(sl) + 1) / len(sl) * 100.0

    ax2.plot(so, yo, color=PALETTE["terracotta"], linewidth=2.2, label=f"无背压 (n={len(so)} 请求)", zorder=4)
    ax2.plot(sl, yl, color=PALETTE["emerald"], linewidth=2.2, label=f"开启背压 (n={len(sl)} 请求)", zorder=4)
    ax2.axhline(99, color=PALETTE["muted"], linestyle=":", linewidth=1.1)
    ax2.text(43.2, 95.8, "P99 (99%)", ha="right", va="top", fontsize=8.0, color=PALETTE["muted"], fontweight="bold")
    ax2.scatter([o_open["latency_ms"]["p99"], o_lim["latency_ms"]["p99"]], [99, 99], color=[PALETTE["terracotta"], PALETTE["emerald"]], s=45, zorder=5)

    open_rps = s_open["job_metrics"]["window_rows_per_second"] / 10_000.0
    lim_rps = s_lim["job_metrics"]["window_rows_per_second"] / 10_000.0
    open_cpu = s_open["derived_metrics"]["process_cpu_pct_mean"]
    lim_cpu = s_lim["derived_metrics"]["process_cpu_pct_mean"]
    open_pg = s_open["derived_metrics"]["pg_container_cpu_pct_mean"]
    lim_pg = s_lim["derived_metrics"]["pg_container_cpu_pct_mean"]

    tradeoff = (
        f"吞吐与资源权衡（2×50万导出 + 2×50万导入）：\n"
        f"• 批处理合计吞吐: {open_rps:.2f}万 → {lim_rps:.2f}万 行/s\n"
        f"• JVM 均值 CPU: {open_cpu:.1f}% → {lim_cpu:.1f}%\n"
        f"• PG 均值 CPU: {open_pg:.1f}% → {lim_pg:.1f}%\n"
        f"• Hikari pending 峰值: 两轮均为 0\n"
        f"• 限流轮第 2 份上传触发 503，重试 202 成功"
    )
    ax2.text(
        0.97,
        0.05,
        tradeoff,
        transform=ax2.transAxes,
        ha="right",
        va="bottom",
        fontsize=8.0,
        color="#1E293B",
        bbox={"boxstyle": "round,pad=0.42", "facecolor": "#F8FAFC", "edgecolor": "#CBD5E1"},
    )

    ax2.set_xlabel("在线请求 HTTP 延迟（ms）")
    ax2.set_ylabel("累计请求占比 CDF（%）")
    ax2.set_title("E2 · 在线延迟整体分布左移（CDF）")
    ax2.set_xlim(12, 44)
    ax2.set_ylim(0, 105)
    ax2.grid(True)
    ax2.legend(loc="center right", bbox_to_anchor=(0.98, 0.72), frameon=True, facecolor="#FFFFFF", edgecolor="#E2E8F0", framealpha=0.92)

    fig.suptitle(
        "实验 E：四任务混合负载下的异步并发槽背压实测（G1GC · 1 GiB 堆 · 30 RPS 在线审计查询）",
        fontsize=12.6,
        fontweight="bold",
        y=1.02,
    )
    save_fig(fig, out_dir / "04-mixed-load-backpressure.png")


# ---------------------------------------------------------------------------
# 图 5：实验 F1 & F2 四大 GC 在 1g 与 512m 堆下的四维综合对比图
# ---------------------------------------------------------------------------
def plot_05_gc_throughput_vs_pause(raw_dir: Path, out_dir: Path) -> None:
    # 对比同口径的百万行 XLSX 导出：F1-export (1 GiB) vs F2 (512 MiB)
    f1_key = {
        "G1": "f1-g1-export",
        "PARALLEL": "f1-parallel-export",
        "ZGC": "f1-zgc-export",
        "GEN_SHENANDOAH": "f1-gen_shenandoah-export",
    }
    f2_key = {
        "G1": "f2-g1",
        "PARALLEL": "f2-parallel",
        "ZGC": "f2-zgc",
        "GEN_SHENANDOAH": "f2-gen_shenandoah",
    }

    rps_1g, rps_512m = [], []
    pmax_1g, pmax_512m = [], []
    cpu_1g, cpu_512m = [], []
    rss_1g, rss_512m = [], []

    for gc in GC_ORDER:
        s1 = load_json(raw_dir / f1_key[gc] / "summary.json")
        s2 = load_json(raw_dir / f2_key[gc] / "summary.json")
        rps_1g.append(s1["job_metrics"]["jobs"]["export"]["rows_per_second"] / 10_000.0)
        rps_512m.append(s2["job_metrics"]["jobs"]["export"]["rows_per_second"] / 10_000.0)
        pmax_1g.append(s1["gc"]["pause_ms"]["max"])
        pmax_512m.append(s2["gc"]["pause_ms"]["max"])
        cpu_1g.append(s1["derived_metrics"]["process_cpu_pct_mean"])
        cpu_512m.append(s2["derived_metrics"]["process_cpu_pct_mean"])
        rss_1g.append(s1["metrics"]["fields"]["process_rss_bytes"]["max"] / MIB)
        rss_512m.append(s2["metrics"]["fields"]["process_rss_bytes"]["max"] / MIB)

    x = np.arange(len(GC_ORDER))
    labels = [GC_LABELS[g] for g in GC_ORDER]
    w = 0.35

    fig, axes = plt.subplots(2, 2, figsize=(13.2, 8.6), gridspec_kw={"hspace": 0.36, "wspace": 0.22})
    fig.subplots_adjust(top=0.84)
    (ax_rps, ax_pause), (ax_cpu, ax_rss) = axes

    def draw_grouped(ax, v1, v2, fmt, ylim=None, logy=False, dy_factor=1.02, dy_add=0.0):
        c1 = [GC_COLORS[g] for g in GC_ORDER]
        c2 = [GC_SOFT_COLORS[g] for g in GC_ORDER]
        b1 = ax.bar(x - w / 2, v1, width=w, color=c1, edgecolor="#FFFFFF", linewidth=0.6, label="1 GiB 堆 (F1)", zorder=3)
        b2 = ax.bar(x + w / 2, v2, width=w, color=c2, edgecolor="#334155", linewidth=0.6, hatch="///", label="512 MiB 堆 (F2)", zorder=3)
        if logy:
            ax.set_yscale("log")
        if ylim is not None:
            ax.set_ylim(*ylim)
        for bars, vals in ((b1, v1), (b2, v2)):
            for b, val in zip(bars, vals):
                y_pos = val * dy_factor if logy else val + dy_add
                ax.text(
                    b.get_x() + b.get_width() / 2,
                    y_pos,
                    fmt.format(val),
                    ha="center",
                    va="bottom",
                    fontsize=8.0,
                    fontweight="bold",
                    color="#1E293B",
                )
        ax.set_xticks(x, labels)
        ax.grid(axis="y")
        return b1, b2

    # 1. 吞吐率
    draw_grouped(ax_rps, rps_1g, rps_512m, "{:.2f}", ylim=(0, 6.6), dy_add=0.10)
    ax_rps.set_ylabel("导出吞吐率（万行/秒）")
    ax_rps.set_title("① 批处理吞吐率（100万行 XLSX 导出，越高越好）")

    # 2. 最大 STW 停顿（对数坐标）
    draw_grouped(ax_pause, pmax_1g, pmax_512m, "{:.3f}", ylim=(0.01, 22.0), logy=True, dy_factor=1.18)
    ax_pause.yaxis.set_major_formatter(FuncFormatter(lambda v, _: f"{v:g}"))
    ax_pause.set_ylabel("最大 STW 停顿（ms，对数坐标）")
    ax_pause.set_title("② GC 最大 STW 停顿（越低越好，数量级差异）")
    ax_pause.text(
        0.98,
        0.95,
        "512 MiB 极限堆下四者全部完赛：\n0 Full GC · 0 ZAllocationStall\n0 疏散失败 · 0 Degenerated",
        transform=ax_pause.transAxes,
        ha="right",
        va="top",
        fontsize=8.0,
        color="#065F46",
        bbox={"boxstyle": "round,pad=0.35", "facecolor": "#ECFDF5", "edgecolor": "#6EE7B7"},
    )

    # 3. 进程 CPU 均值占用
    draw_grouped(ax_cpu, cpu_1g, cpu_512m, "{:.1f}%", ylim=(0, 128), dy_add=1.8)
    ax_cpu.set_ylabel("JVM 进程 CPU 均值（%，单核=100%）")
    ax_cpu.set_title("③ CPU 占用均值（含业务、JIT 与并发 GC 线程）")

    # 4. OS RSS 驻留内存峰值
    draw_grouped(ax_rss, rss_1g, rss_512m, "{:.0f}", ylim=(0, 2000), dy_add=28)
    ax_rss.set_ylabel("OS RSS 驻留内存峰值（MiB）")
    ax_rss.set_title("④ 进程物理内存峰值 RSS（越低越省容器内存）")

    # 统一顶部图例（用中性色块说明实心=1 GiB，斜纹=512 MiB）
    from matplotlib.patches import Patch

    legend_handles = [
        Patch(facecolor="#475569", edgecolor="#FFFFFF", label="实心柱：1 GiB 堆 (F1 · 100万行 XLSX 导出)"),
        Patch(facecolor="#CBD5E1", edgecolor="#334155", hatch="///", label="斜纹柱：512 MiB 堆 (F2 · 100万行 XLSX 导出)"),
    ]
    fig.legend(handles=legend_handles, loc="upper center", bbox_to_anchor=(0.5, 0.93), ncol=2, frameon=False, fontsize=9.3)

    fig.suptitle(
        "实验 F1 & F2：JDK 25 四大垃圾回收器在 1 GiB 与 512 MiB 堆下的综合横评",
        fontsize=13.0,
        fontweight="bold",
        y=0.975,
    )
    save_fig(fig, out_dir / "05-gc-throughput-vs-pause.png")


# ---------------------------------------------------------------------------
# 图 6：实验 F3 混合负载下四大 GC 对在线接口尾延迟影响对比图
# ---------------------------------------------------------------------------
def plot_06_gc_mixed_tail_latency(raw_dir: Path, out_dir: Path) -> None:
    case_map = {
        "G1": "f3-g1",
        "PARALLEL": "f3-parallel",
        "ZGC": "f3-zgc",
        "GEN_SHENANDOAH": "f3-gen_shenandoah",
    }

    online_stats: dict[str, dict] = {}
    summaries: dict[str, dict] = {}
    raw_lats: dict[str, np.ndarray] = {}
    for gc in GC_ORDER:
        cdir = raw_dir / case_map[gc]
        online_stats[gc] = load_json(cdir / "online.json")
        summaries[gc] = load_json(cdir / "summary.json")
        raw_lats[gc] = load_online_latencies(cdir)

    fig, (ax1, ax2) = plt.subplots(
        1, 2, figsize=(13.2, 5.4), gridspec_kw={"width_ratios": [1.35, 1.0], "wspace": 0.22}
    )

    # 左图：P50 / P95 / P99 / Max 分组柱状图
    pcts = [("p50", "P50"), ("p95", "P95"), ("p99", "P99"), ("max", "Max")]
    x = np.arange(len(pcts))
    w = 0.19
    offsets = [-1.5 * w, -0.5 * w, 0.5 * w, 1.5 * w]

    for gc, off in zip(GC_ORDER, offsets):
        vals = [online_stats[gc]["latency_ms"][k] for k, _ in pcts]
        bars = ax1.bar(x + off, vals, width=w, color=GC_COLORS[gc], label=GC_LABELS[gc], zorder=3)
        for b, v in zip(bars, vals):
            ax1.text(
                b.get_x() + b.get_width() / 2,
                v + 1.3,
                f"{v:.1f}",
                ha="center",
                va="bottom",
                fontsize=7.3,
                fontweight="bold",
                color="#1E293B",
            )

    ax1.set_xticks(x, [lbl for _, lbl in pcts])
    ax1.set_xlabel("在线审计分页接口 HTTP 延迟分位（30 RPS + 2 × 100万行并发导出）")
    ax1.set_ylabel("响应延迟（ms）")
    ax1.set_title("F3-1 · 在线尾延迟核心分位对比（P50 / P95 / P99 / Max）")
    ax1.set_ylim(0, 126)
    ax1.grid(axis="y")
    ax1.legend(loc="upper left", ncol=2, fontsize=8.6)

    # 右图：P90 ~ P100 尾部经验分位数曲线
    q_grid = np.linspace(90.0, 100.0, 101)
    for gc in GC_ORDER:
        q_vals = np.percentile(raw_lats[gc], q_grid, method="nearest")
        ax2.plot(q_grid, q_vals, linewidth=2.1, color=GC_COLORS[gc], label=GC_LABELS[gc], zorder=4)

    ax2.axvline(99.0, color=PALETTE["muted"], linestyle=":", linewidth=1.15)
    ax2.text(98.85, 117, "P99", ha="right", va="top", fontsize=8.3, color=PALETTE["muted"], fontweight="bold")

    # 在右下角给出各 GC 对应的 STW 与批处理吞吐，避免误把所有尾延迟都归因于 GC
    lines = ["同窗口批处理吞吐 & GC Max STW："]
    for gc in GC_ORDER:
        brps = summaries[gc]["job_metrics"]["window_rows_per_second"] / 10_000.0
        gmax = summaries[gc]["gc"]["pause_ms"]["max"]
        lines.append(f"• {GC_LABELS[gc]}: {brps:.2f}万行/s · STW≤{gmax:.3f} ms")
    lines.append("注：PG CPU 均值 ~300%，单次观测相近 P99 存在波动")

    ax2.text(
        0.03,
        0.96,
        "\n".join(lines),
        transform=ax2.transAxes,
        ha="left",
        va="top",
        fontsize=7.7,
        color="#1E293B",
        bbox={"boxstyle": "round,pad=0.38", "facecolor": "#F8FAFC", "edgecolor": "#CBD5E1", "alpha": 0.95},
    )

    ax2.set_xlabel("延迟分位区间（P90 → P100）")
    ax2.set_ylabel("响应延迟（ms）")
    ax2.set_title("F3-2 · P90~P100 长尾发散曲线（实测全样本）")
    ax2.set_xlim(90.0, 100.2)
    ax2.set_ylim(35, 122)
    ax2.grid(True)
    ax2.legend(loc="center left", bbox_to_anchor=(0.02, 0.45), frameon=True, facecolor="#FFFFFF", edgecolor="#E2E8F0", framealpha=0.92, fontsize=8.3)

    fig.suptitle(
        "实验 F3：1 GiB 堆双百万行并发导出下，四大 GC 对 30 RPS 在线接口尾延迟的影响",
        fontsize=12.6,
        fontweight="bold",
        y=1.02,
    )
    save_fig(fig, out_dir / "06-gc-mixed-tail-latency.png")


def main() -> None:
    parser = argparse.ArgumentParser(description="从真实压测归档生成 6 张 300 DPI 高清图表")
    parser.add_argument(
        "archive",
        nargs="?",
        type=Path,
        default=Path("docs/benchmarks/fesod-import-export"),
        help="压测归档根目录（默认 docs/benchmarks/fesod-import-export）",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=None,
        help="图表输出目录（默认 <archive>/charts）",
    )
    args = parser.parse_args()
    raw_dir = args.archive / "raw"
    out_dir = args.output if args.output is not None else args.archive / "charts"
    if not raw_dir.is_dir():
        raise SystemExit(f"未找到原始数据目录：{raw_dir}")

    font_used = configure_style()
    print(f"Using CJK font: {font_used}")

    generators = [
        ("01-export-scaling.png", plot_01_export_scaling),
        ("02-low-heap-512m.png", plot_02_low_heap_512m),
        ("03-import-strategies.png", plot_03_import_strategies),
        ("04-mixed-load-backpressure.png", plot_04_mixed_load_backpressure),
        ("05-gc-throughput-vs-pause.png", plot_05_gc_throughput_vs_pause),
        ("06-gc-mixed-tail-latency.png", plot_06_gc_mixed_tail_latency),
    ]
    for filename, fn in generators:
        fn(raw_dir, out_dir)
        print(f"Generated {out_dir / filename}")


if __name__ == "__main__":
    main()
