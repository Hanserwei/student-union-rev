package com.studentunion.report.infrastructure;

import java.sql.Timestamp;
import java.sql.Types;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.report.domain.review.ReportReviewEvent;

/** 在产生审核变更的事务内同步追加决策，流水写入失败时回滚聚合及公开事件。 */
@Component
class ReportReviewJournal {
    private final JdbcClient jdbc;

    ReportReviewJournal(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void append(ReportReviewEvent event) {
        jdbc.sql("""
                INSERT INTO report_review_event
                    (id, report_id, reviewer_user_id, decision, compliance_verified, evidence_verified, reason, occurred_at, authorized_media_bonus)
                VALUES (:id, :report, :actor, :decision, :compliance, :evidence, :reason, :occurred, :mediaBonus)
                """).param("id", event.id()).param("report", event.reportId()).param("actor", event.reviewerUserId())
                .param("decision", event.decision().name()).param("compliance", event.complianceVerified())
                .param("evidence", event.evidenceVerified()).param("reason", event.reason(), Types.VARCHAR)
                .param("mediaBonus", event.authorizedMediaBonus()).param("occurred", Timestamp.from(event.occurredAt())).update();
    }
}
