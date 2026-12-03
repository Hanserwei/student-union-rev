package com.studentunion.incentive.domain.activity;

import java.util.UUID;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.jdbc.AuditedAggregate;

/** 活动发布状态与内容共享一个版本，编辑资料时保留已有发布决定。 */
@Table("incentive_activity")
public final class IncentiveActivity extends AuditedAggregate {
    @Id private final UUID id;
    @Embedded.Empty private ActivityContent content;
    private ActivityPublication publishStatus;

    IncentiveActivity(UUID id, ActivityContent content, ActivityPublication publishStatus) {
        this.id = id;
        this.content = content;
        this.publishStatus = publishStatus;
    }

    /** 创建尚未向会员开放的草稿。 */
    public static IncentiveActivity draft(ActivityContent content) {
        content.validate();
        return new IncentiveActivity(UUID.randomUUID(), content, ActivityPublication.DRAFT);
    }

    /** 整包替换展示资料，拒绝非法链接或倒置的有效窗口。 */
    public void revise(ActivityContent revised) {
        revised.validate();
        content = revised;
    }

    /** 发布前重新核验存量草稿，避免旧的非 HTTPS 封面进入会员投影。 */
    public void publish() {
        content.validate();
        publishStatus = ActivityPublication.PUBLISHED;
    }

    /** 停止展示并保留历史活动与引用。 */
    public void archive() { publishStatus = ActivityPublication.ARCHIVED; }

    /** 稳定标识用于关联运营审计。 */
    public UUID id() { return id; }
}
