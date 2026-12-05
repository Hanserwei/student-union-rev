package com.studentunion.shared.security;

import java.util.Locale;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;

import com.studentunion.shared.domain.CityCode;

/** 为跨模块持久化测试建立有效账号、审核角色与分城授权，复用生产查询所要求的完整关系。 */
public final class ReviewerCityFixture {
    private ReviewerCityFixture() {}

    /** 将指定审核员分配至已登记城市。重复准备同一测试账号及授权时保留原有记录。 */
    public static void grant(JdbcClient jdbc, UUID reviewerId, CityCode city) {
        String identifier = reviewerId.toString().replace("-", "");
        jdbc.sql("""
                INSERT INTO user_account(id, username, display_name, invite_code, status)
                VALUES (?, ?, '测试审核员', ?, 'ACTIVE') ON CONFLICT (id) DO NOTHING
                """).params(reviewerId, identifier, identifier.toUpperCase(Locale.ROOT)).update();
        jdbc.sql("INSERT INTO user_role(user_id, role) VALUES (?, 'REVIEWER') ON CONFLICT DO NOTHING")
                .param(reviewerId).update();
        jdbc.sql("INSERT INTO reviewer_city_grant(user_id, city_code) VALUES (?, ?) ON CONFLICT DO NOTHING")
                .params(reviewerId, city.value()).update();
    }
}
