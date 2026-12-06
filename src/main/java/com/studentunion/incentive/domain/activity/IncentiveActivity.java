package com.studentunion.incentive.domain.activity;

import java.util.Objects;
import java.util.UUID;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 活动发布状态与内容共享一个版本，编辑资料时保留已有发布决定。 */
@Table("incentive_activity")
public final class IncentiveActivity extends AuditedAggregate {
    @Id private final UUID id;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private ActivityContent content;
    private ActivityPublication publishStatus;

    IncentiveActivity(UUID id, ActivityContent content, ActivityPublication publishStatus) {
        this.id = id;
        this.content = Objects.requireNonNull(content, "活动资料");
        this.publishStatus = publishStatus;
    }

    /** 创建尚未向会员开放的草稿。 */
    public static IncentiveActivity draft(ActivityContent content) {
        return new IncentiveActivity(UUID.randomUUID(), content, ActivityPublication.DRAFT);
    }

    /** 整包替换展示资料，拒绝非法链接或倒置的有效窗口。 */
    public void revise(ActivityContent revised) {
        content = Objects.requireNonNull(revised, "活动资料");
    }

    /** 发布后会员可在指定的生效窗口内查看活动。 */
    public void publish() {
        publishStatus = ActivityPublication.PUBLISHED;
    }

    /** 停止展示并保留历史活动与引用。 */
    public void archive() { publishStatus = ActivityPublication.ARCHIVED; }

    /** 稳定标识用于关联运营审计。 */
    public UUID id() { return id; }

    /**
     * 只允许清理草稿或已归档的活动。
     * @throws ConflictException 活动已发布
     */
    public void requireDeletable() {
        if (publishStatus != ActivityPublication.DRAFT && publishStatus != ActivityPublication.ARCHIVED) {
            throw new ConflictException("已发布活动请先归档再删除");
        }
    }

    /** 运营审计留存删除前的配置标题。 */
    public String title() { return content.title(); }
}
