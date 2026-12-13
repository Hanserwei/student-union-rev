package com.studentunion.shared.jdbc;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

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

    /**
     * 用同一组筛选参数先计数再读取当前页，调用方事务决定两次读取的快照边界。
     * @param columns 读模型声明的固定投影列
     * @param page 零基页号与受限页长
     * @param mapper 按投影列装配一行结果
     * @return 保留原始页参数和完整命中数的分页
     */
    public <T> PageResult<T> readPage(String columns, PageQuery page, RowMapper<T> mapper) {
        long total = count();
        List<T> items = page(columns, page).query(mapper).list();
        return new PageResult<>(items, page, total);
    }

    /**
     * 在同一条 SQL 内取得总数和页内投影，供已加入 READ_COMMITTED 写事务的查询使用。
     * 总数左联分页结果，越过末页仍有一行计数。序号保留读模型指定的稳定顺序。
     *
     * @param columns 固定投影列，不使用 list_total 和 list_row 两个内部别名
     * @param page 零基页号与受限页长
     * @param mapper 按投影列名装配一行结果
     * @return 同一语句快照下的分页，空页仍保留命中总数
     */
    public <T> PageResult<T> readSnapshotPage(String columns, PageQuery page, RowMapper<T> mapper) {
        String projection = columns + ", row_number() OVER (ORDER BY " + orderBy + ") AS list_row";
        String sql = """
                SELECT totals.list_total, items.*
                FROM (SELECT count(*) AS list_total %s) totals
                LEFT JOIN (%s OFFSET :listOffset) items ON true
                ORDER BY items.list_row
                """.formatted(from, select(projection));
        return bind.apply(sql).param("listLimit", page.size()).param("listOffset", page.offset())
                .query(rs -> {
                    List<T> items = new ArrayList<>();
                    long total = 0;
                    while (rs.next()) {
                        total = rs.getLong("list_total");
                        if (rs.getObject("list_row") != null) {
                            items.add(mapper.mapRow(rs, items.size()));
                        }
                    }
                    return new PageResult<>(items, page, total);
                });
    }

    /** 从首行起读取指定上限，以 SQL LIMIT 约束数据库返回的记录数。 */
    public JdbcClient.StatementSpec first(String columns, int limit) {
        return bind.apply(select(columns)).param("listLimit", limit);
    }

    private String select(String columns) {
        return "SELECT " + columns + " " + from + " ORDER BY " + orderBy + " LIMIT :listLimit";
    }
}
