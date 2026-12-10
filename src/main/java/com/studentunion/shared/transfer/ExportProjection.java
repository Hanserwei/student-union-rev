package com.studentunion.shared.transfer;

/**
 * 可嵌入外层范围查询的固定 SELECT。时间和 UUID 列同时出现在导出附件中。
 * @param select 由业务模块编写的白名单 SQL，不含外部输入、排序或行数上限
 * @param timeColumn 投影中用于倒序续读的非空 timestamptz 列别名
 * @param idColumn 同一时间内提供全序的非空 UUID 列别名
 */
public record ExportProjection(String select, String timeColumn, String idColumn) {}
