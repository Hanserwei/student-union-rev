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

    /** 按城市串行化并发导入的检查与提交，预检只读，不阻塞实际迁移。
     * @throws BusinessException 至少一个编号已经被当前城市的档案或历史链接占用
     */
    public void requireAvailable(CityCode city, Set<String> codes, boolean dryRun) {
        if (!dryRun) {
            jdbc.sql("SELECT pg_advisory_xact_lock(19547, hashtext(?))").param(city.value())
                    .query((row, index) -> true).single();
        }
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
