package com.studentunion.incentive.application.operations;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.IncentiveAudit;
import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.incentive.domain.activity.ActivityContent;
import com.studentunion.incentive.domain.activity.ActivityRepository;
import com.studentunion.incentive.domain.activity.IncentiveActivity;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.order.OrderAllocation;
import com.studentunion.shared.order.OrderBatch;
import com.studentunion.shared.order.OrderItem;

/** 活动资料和发布决定均使用同一聚合版本。 */
@Service
@Transactional
public class ActivityAdminService {
    private final ActivityRepository activities;
    private final IncentiveConfigAudit audit;
    private final OrderAllocation orders;

    ActivityAdminService(ActivityRepository activities, IncentiveConfigAudit audit, OrderAllocation orders) {
        this.activities = activities;
        this.audit = audit;
        this.orders = orders;
    }

    /** 创建草稿并返回其初始版本。 */
    public IncentiveConfigRevision create(ActivityContent content, @Nullable Integer sortOrder) {
        int order = orders.resolve(sortOrder, "incentive:activities", activities::maxOrder);
        return save(IncentiveActivity.draft(content, order), IncentiveAudit.ACTIVITY_CREATED);
    }

    /** 核对版本后整包修订活动文案与窗口。 */
    public IncentiveConfigRevision revise(UUID id, long version, ActivityContent content, @Nullable Integer sortOrder) {
        IncentiveActivity activity = current(id, version);
        activity.revise(content);
        if (sortOrder != null) {
            activity.reorder(sortOrder);
        }
        return save(activity, IncentiveAudit.ACTIVITY_UPDATED);
    }

    /** 显式发布运营人员确认的活动版本。 */
    public IncentiveConfigRevision publish(UUID id, long version) {
        IncentiveActivity activity = current(id, version);
        activity.publish();
        return save(activity, IncentiveAudit.ACTIVITY_PUBLISHED);
    }

    /** 归档后活动从会员可见列表移除。 */
    public IncentiveConfigRevision archive(UUID id, long version) {
        IncentiveActivity activity = current(id, version);
        activity.archive();
        return save(activity, IncentiveAudit.ACTIVITY_ARCHIVED);
    }

    /**
     * 核对配置状态与版本后删除，审计快照随删除一并提交。
     * @throws ConflictException 删除条件不满足或配置已被修改
     * @throws ResourceNotFoundException 配置不存在
     */
    public void delete(UUID id, long version, String reason) {
        IncentiveActivity activity = current(id, version);
        activity.requireDeletable();
        activities.delete(activity);
        audit.recordDeletion(IncentiveAudit.ACTIVITY_DELETED, id, reason,
                Map.of("title", activity.title(), "version", version));
    }

    /** 原子重排活动，保留运营配置，按请求顺序返回各项的新版本。 */
    public List<IncentiveConfigRevision> reorder(List<OrderItem> items) {
        Map<UUID, Long> versions = OrderBatch.apply(items, this::find, IncentiveActivity::reorder, activities::save);
        return audit.reordered(IncentiveAudit.ACTIVITIES_REORDERED, items, versions);
    }

    private IncentiveActivity find(UUID id) {
        return activities.findById(id).orElseThrow(() -> new ResourceNotFoundException("活动不存在"));
    }

    private IncentiveActivity current(UUID id, long version) {
        IncentiveActivity activity = find(id);
        AggregateVersions.require(activity, version);
        return activity;
    }

    private IncentiveConfigRevision save(IncentiveActivity activity, AuditAction action) {
        long version = Objects.requireNonNull(activities.save(activity).version());
        return audit.record(action, activity.id().toString(), version, Map.of("version", version));
    }
}
