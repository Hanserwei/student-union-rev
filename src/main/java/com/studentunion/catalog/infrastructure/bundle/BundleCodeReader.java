package com.studentunion.catalog.infrastructure.bundle;

import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;

/** 同城展示编号和历史别名跨两张表，不能只依靠两张表各自的唯一约束。 */
@Component
public final class BundleCodeReader {
    private final JdbcClient jdbc;

    BundleCodeReader(JdbcClient jdbc) { this.jdbc = jdbc; }

    /**
     * 文件处理结束后才进入同城提交队列。读已提交事务在取得锁后的下一条语句才能看到前一批占用的编号。
     * @throws BusinessException 编号或别名已被其他档案占用
     */
    public void lockAndCheck(CityCode city, Set<String> codes) {
        jdbc.sql("SELECT pg_advisory_xact_lock(19547, hashtext(?))").param(city.value())
                .query((row, index) -> true).single();
        requireAvailable(city, codes);
    }

    /**
     * 预检与上传前筛查均不持锁，不能据此直接保存。
     * @throws BusinessException 编号或别名已被其他档案占用
     */
    public void requireAvailable(CityCode city, Set<String> codes) {
        jdbc.sql("""
                SELECT display_code AS code FROM listing WHERE city_code = :city AND display_code IN (:codes)
                UNION ALL
                SELECT alias_code FROM listing_code_alias WHERE city_code = :city AND alias_code IN (:codes)
                LIMIT 1
                """).param("city", city.value()).param("codes", codes).query(String.class).optional()
                .ifPresent(code -> {
                    throw new BusinessException("同城档案编号或历史别名已存在，已跳过：" + code);
                });
    }
}
