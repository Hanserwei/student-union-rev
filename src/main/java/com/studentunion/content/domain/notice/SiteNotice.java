package com.studentunion.content.domain.notice;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.content.domain.EditorialText;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 全站或分城通知条，空结束时间表示长期有效。 */
@Table("site_notice")
public final class SiteNotice extends AuditedAggregate {
    @Id private final UUID id;
    private final @Nullable CityCode cityCode;
    private String title;
    private String summary;
    private String content;
    private Instant startsAt;
    private @Nullable Instant endsAt;
    private int sortOrder;
    private boolean enabled;
    @MappedCollection(idColumn = "notice_id", keyColumn = "sort_order")
    private List<NoticeLink> links;

    /** 时间窗须非空，编辑顺序即站外导航的展示顺序。 */
    public SiteNotice(UUID id, @Nullable CityCode cityCode, String title, String summary, String content,
            Instant startsAt, @Nullable Instant endsAt, boolean enabled, int sortOrder, List<NoticeLink> links) {
        this.id = Objects.requireNonNull(id, "缺少通知标识");
        this.cityCode = cityCode;
        revise(title, summary, content, links);
        reschedule(startsAt, endsAt, sortOrder);
        this.enabled = enabled;
    }

    /**
     * 修订同一通知的文案和导航后暂停展示，保留原记录及其计划时间窗。
     * @throws IllegalArgumentException 文案为空白或正文含不安全的导航或 HTML
     */
    public void revise(String title, String summary, String content, List<NoticeLink> links) {
        EditorialText.required(title);
        EditorialText.required(summary);
        EditorialText.body(content);
        List<NoticeLink> checkedLinks = List.copyOf(links);

        this.title = title;
        this.summary = summary;
        this.content = content;
        this.links = checkedLinks;
        enabled = false;
    }

    /**
     * 更改有效窗口和展示顺序，确认新计划后可再次启用。
     * @throws IllegalArgumentException 结束时间不晚于开始时间或排序为负
     */
    public void reschedule(Instant startsAt, @Nullable Instant endsAt, @Nullable Integer sortOrder) {
        Objects.requireNonNull(startsAt, "缺少通知开始时间");
        if (endsAt != null && !endsAt.isAfter(startsAt)) {
            throw new IllegalArgumentException("结束时间须晚于开始时间");
        }
        if (sortOrder != null) {
            reorder(sortOrder);
        }

        this.startsAt = startsAt;
        this.endsAt = endsAt;
        enabled = false;
    }

    /** 允许已确认的通知在计划时间窗内展示。 */
    public void enable() {
        enabled = true;
    }

    /** 左闭右开区间让相邻通知能够在同一时刻交替显示。 */
    public boolean isActiveAt(Instant now) {
        return enabled && !now.isBefore(startsAt) && (endsAt == null || now.isBefore(endsAt));
    }

    /** 停止通知展示，保留计划时间窗供编辑追溯。 */
    public void disable() {
        enabled = false;
    }

    /** 后台以持久化范围校验编辑请求，空城市代表全站内容。 */
    public @Nullable CityCode cityCode() {
        return cityCode;
    }

    /**
     * 核对通知条的删除条件，拒绝删除仍在展示的内容。
     * @throws ConflictException 通知启用中
     */
    public void requireDeletable() {
        if (enabled) {
            throw new ConflictException("启用中的通知条请先停用再删除");
        }
    }

    /** 提供删除前审计快照使用的通知条标题。 */
    public String title() {
        return title;
    }

    /** 仅更改展示位置，保留已确认的启用状态与生效窗口。 */
    public void reorder(int sortOrder) {
        this.sortOrder = EditorialText.order(sortOrder);
    }
}
