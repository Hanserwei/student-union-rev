package com.studentunion.identity.infrastructure;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.identity.ProfileAvatarUrl;
import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;

@Repository
class JdbcUserProfileLookup implements UserProfileLookup {
    private final JdbcClient jdbc;
    JdbcUserProfileLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean accountExists(UUID userId) {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM user_account WHERE id=?)")
                .param(userId).query(Boolean.class).single();
    }

    @Override
    public Map<UUID, PublicAuthorSummary> findPublicAuthors(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("""
                SELECT a.id, a.display_name, a.avatar_url, (e.id IS NOT NULL) AS bound
                FROM user_account a LEFT JOIN external_identity e ON e.user_id=a.id AND e.provider='TELEGRAM'
                WHERE a.status='ACTIVE' AND a.id IN (:ids)
                """).param("ids", userIds).query((rs, row) -> {
                    String avatar = rs.getString("avatar_url");
                    return new PublicAuthorSummary(rs.getObject("id", UUID.class), rs.getString("display_name"),
                            avatar == null ? null : new ProfileAvatarUrl(avatar), rs.getBoolean("bound"));
                }).list().stream().collect(Collectors.toUnmodifiableMap(PublicAuthorSummary::userId, Function.identity()));
    }
}
