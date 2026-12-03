package com.studentunion.identity.infrastructure;

import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.shared.security.ReviewerCityGrantLookup;

/** 每次审核操作重新检查站内状态和角色，历史残留分城不能单独形成授权。 */
@Repository
class JdbcReviewerCityGrantLookup implements ReviewerCityGrantLookup {
    private final JdbcClient jdbc;

    JdbcReviewerCityGrantLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 返回仍具审核资格的账号分城，站点启用状态由共享授权策略统一核验。 */
    @Override
    public Set<String> grantedCities(UUID reviewerUserId) {
        return Set.copyOf(jdbc.sql("""
                SELECT g.city_code FROM reviewer_city_grant g
                JOIN user_account a ON a.id=g.user_id AND a.status='ACTIVE'
                JOIN user_role r ON r.user_id=g.user_id AND r.role='REVIEWER'
                WHERE g.user_id=?
                """).param(reviewerUserId).query(String.class).list());
    }
}
