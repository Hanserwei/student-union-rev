package com.studentunion.content.infrastructure.admin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 计数和数据查询共用完全相同的条件。列名与 SQL 片段仅接受调用方编写的常量。 */
final class ContentPageQuery {
    private final JdbcClient jdbc;
    private final StringBuilder from;
    private final Map<String, Object> parameters = new HashMap<>();

    ContentPageQuery(JdbcClient jdbc, String table, @Nullable String cityCode) {
        this.jdbc = jdbc;
        from = new StringBuilder(" FROM ").append(table).append(" WHERE true");
        if (cityCode != null) {
            equal("city_code", new CityCode(cityCode).value());
        }
    }

    void equal(String column, @Nullable Object value) {
        if (value != null) {
            condition(column + " = :" + column);
            bind(column, value instanceof Enum<?> option ? option.name() : value);
        }
    }

    void condition(String predicate) {
        from.append(" AND (").append(predicate).append(")");
    }

    void bind(String key, Object value) {
        parameters.put(key, value);
    }

    void search(String expression, @Nullable String term) {
        if (term != null && !term.isBlank()) {
            // strpos 保留用户输入中 %、_ 的字面语义。
            condition("strpos(lower(" + expression + "), lower(:q)) > 0");
            bind("q", term.strip());
        }
    }

    <T> PageResult<T> page(String columns, ContentListOrder order, PageQuery page, RowMapper<T> mapper) {
        long total = jdbc.sql("SELECT count(*)" + from).params(parameters).query(Long.class).single();
        List<T> rows = jdbc.sql("SELECT " + columns + from + " ORDER BY " + order.sql + " LIMIT :size OFFSET :offset")
                .params(parameters).param("size", page.size()).param("offset", page.offset()).query(mapper).list();
        return new PageResult<>(rows, page, total);
    }
}
