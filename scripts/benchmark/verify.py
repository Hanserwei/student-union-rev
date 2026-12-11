#!/usr/bin/env python3
"""核验十万行试跑的附件和指标，可对已归档的实验目录重新执行。"""
import csv
from collections import Counter
from datetime import datetime
import math
from pathlib import Path
import sys
from xml.etree import ElementTree as XML
from zipfile import ZipFile

NS = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
SENTINEL = "'=SUM(A1:A2)"


def require(ok, message):
    if not ok:
        raise ValueError(message)


def workbook(path):
    data_rows = formulas = escaped = 0
    with ZipFile(path) as archive:
        # SXSSF 通常用内联文本，亦接受带共享字符串表的工作簿。
        sentinel_ids = set()
        if "xl/sharedStrings.xml" in archive.namelist():
            with archive.open("xl/sharedStrings.xml") as source:
                index = 0
                for _, element in XML.iterparse(source):
                    if element.tag == NS + "si":
                        if "".join(element.itertext()) == SENTINEL:
                            sentinel_ids.add(str(index))
                        index += 1
                        element.clear()
        sheets = [name for name in archive.namelist()
                  if name.startswith("xl/worksheets/sheet") and name.endswith(".xml")]
        for sheet in sheets:
            rows = 0
            with archive.open(sheet) as source:
                for _, row in XML.iterparse(source):
                    if row.tag != NS + "row":
                        continue
                    rows += 1
                    for cell in row:
                        formulas += cell.find(NS + "f") is not None
                        if cell.get("t") == "s":
                            escaped += cell.findtext(NS + "v") in sentinel_ids
                        else:
                            escaped += "".join(cell.itertext()) == SENTINEL
                    row.clear()
            require(rows >= 1, f"{sheet} 缺少表头")
            data_rows += rows - 1
    return data_rows, formulas, escaped


def check_samples(path):
    dirty = Counter()
    with path.open(newline="", encoding="utf-8") as source:
        rows = csv.DictReader(source)
        require(rows.fieldnames == ["telegramUserId", "statDate", "messageCount", "sampledAt"], "CSV 表头错误")
        count = 0
        for row in rows:
            count += 1
            if row["statDate"] == "invalid-date":
                dirty["date"] += 1
            elif int(row["messageCount"]) < 0:
                dirty["negative"] += 1
            elif int(row["telegramUserId"]) > 7_000_100_000:
                dirty["unbound"] += 1
    require(count == 100000 and dirty == {"date": 667, "negative": 667, "unbound": 666}, "CSV 脏行配额错误")


def check_metrics(path):
    with path.open(newline="") as source:
        rows = list(csv.DictReader(source))
    require(len(rows) >= 2, "缺少完整采样周期")
    elapsed = wal = 0
    optional = {"old_gen_used_bytes", "pg_container_cpu_seconds_total", "jvm_allocated_bytes_total",
                "hikari_active", "hikari_pending", "hikari_usage_count", "hikari_usage_total_seconds"}
    cumulative = ("process_cpu_seconds_total", "pg_container_cpu_seconds_total", "jvm_allocated_bytes_total",
                  "hikari_usage_count", "hikari_usage_total_seconds")
    previous_counters = {}
    peaks = {"tmp_fs": 0, "jvm_tmp": 0, "work": 0}
    for row in rows:
        datetime.fromisoformat(row.pop("utc"))
        values = {k: float(v) for k, v in row.items() if v != "" or k not in optional}
        require(all(math.isfinite(v) and v >= 0 for v in values.values()), "指标出现缺失值或无效值")
        for name in cumulative:
            if name in values:
                require(values[name] >= previous_counters.get(name, 0), f"{name} 累计值回退")
                previous_counters[name] = values[name]
        for name in ("hikari_active", "hikari_pending", "hikari_usage_count"):
            if name in values:
                require(values[name].is_integer(), f"{name} 不是整数")
        require(values["elapsed_s"] > elapsed and values["wal_bytes_since_start"] >= wal, "采样时钟或 WAL 回退")
        elapsed, wal = values["elapsed_s"], values["wal_bytes_since_start"]
        for name, previous in peaks.items():
            peaks[name] = max(previous, values[f"{name}_used_bytes"])
            require(peaks[name] == values[f"{name}_peak_bytes"], f"{name} 峰值错误")
    require(wal > 0, "采样窗口未覆盖写入")
    return len(rows)


if __name__ == "__main__":
    out = Path(sys.argv[1])
    check_samples(out / "samples/speech-samples.csv")
    require(workbook(out / "audit.xlsx") == (100000, 0, 1000), "审计行数或公式转义不符")
    require(workbook(out / "errors.xlsx") == (2000, 0, 0), "逐行错误回执不符")
    samples = check_metrics(out / "run/metrics.csv")
    print(f"已核验 100000 条导出、1000 条公式转义、2000 条错误回执和 {samples} 行指标")
