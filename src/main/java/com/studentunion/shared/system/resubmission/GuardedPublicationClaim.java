package com.studentunion.shared.system.resubmission;

import java.util.UUID;

import org.aopalliance.intercept.MethodInvocation;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 将状态复核和原生 markResubmitted 更新绑定在同一行锁下，锁在监听器调用前释放。 */
@Component
class GuardedPublicationClaim {
    private final JdbcClient jdbc;

    GuardedPublicationClaim(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 2.2 原生更新只拒绝已完成或 RESUBMITTED。PROCESSING 表示监听器已经接手，
     * 必须跳过，且要排除选中之后已完成一次处理又转回 FAILED 的记录。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    boolean tryClaim(PublicationCandidate candidate, MethodInvocation nativeClaim) throws Throwable {
        boolean claimable = jdbc.sql("""
                SELECT id FROM event_publication WHERE id=? AND completion_date IS NULL
                   AND status IN ('FAILED','PUBLISHED') AND status=? AND completion_attempts=?
                 FOR UPDATE
                """).params(candidate.id(), candidate.status(), candidate.attempts())
                .query(UUID.class).optional().isPresent();
        return claimable && Boolean.TRUE.equals(nativeClaim.proceed());
    }
}
