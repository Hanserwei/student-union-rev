package com.studentunion.shared.jdbc;

import java.util.function.Function;

import org.springframework.jdbc.core.simple.JdbcClient;

import com.studentunion.shared.domain.PageQuery;

/** 让同一列表的计数、分页与有界读取共用筛选绑定和稳定排序。SQL 片段均由读模型定义。 */
public final class JdbcListQuery {
    private final String from;
    private final String orderBy;
    private final Function<String, JdbcClient.StatementSpec> bind;

    /** from 包含关联和筛选谓词，bind 仅通过 JDBC 参数传入筛选值。 */
    public JdbcListQuery(String from, String orderBy, Function<String, JdbcClient.StatementSpec> bind) {
        this.from = from;
        this.orderBy = orderBy;
        this.bind = bind;
    }

    /** 返回全部匹配记录数，供分页响应报告总量。 */
    public long count() {
        return bind.apply("SELECT count(*) " + from).query(Long.class).single();
    }

    /** 按列表顺序返回一页，列清单取自调用方的固定投影。 */
    public JdbcClient.StatementSpec page(String columns, PageQuery page) {
        return bind.apply(select(columns) + " OFFSET :listOffset")
                .param("listLimit", page.size()).param("listOffset", page.offset());
    }

    /** 从首行起读取指定上限，以 SQL LIMIT 约束数据库返回的记录数。 */
    public JdbcClient.StatementSpec first(String columns, int limit) {
        return bind.apply(select(columns)).param("listLimit", limit);
    }

    private String select(String columns) {
        return "SELECT " + columns + " " + from + " ORDER BY " + orderBy + " LIMIT :listLimit";
    }
}
