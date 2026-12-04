package com.studentunion.shared.system.resubmission;

import java.util.Optional;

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
        Optional<Boolean> legacyCounter = jdbc.sql("""
                SELECT completion_attempts IS NULL FROM event_publication WHERE id=? AND completion_date IS NULL
                   AND status IN ('FAILED','PUBLISHED') AND status=? AND coalesce(completion_attempts,0)=?
                 FOR UPDATE
                """).params(candidate.id(), candidate.status(), candidate.attempts()).query(Boolean.class).optional();
        if (legacyCounter.isEmpty()) return false;
        if (legacyCounter.get()) {
            // V1 允许空计数。框架按原值加一，先还原 JDBC 读取的零值才能保留实际代次。
            jdbc.sql("UPDATE event_publication SET completion_attempts=0 WHERE id=?").param(candidate.id()).update();
        }
        return Boolean.TRUE.equals(nativeClaim.proceed());
    }
}
