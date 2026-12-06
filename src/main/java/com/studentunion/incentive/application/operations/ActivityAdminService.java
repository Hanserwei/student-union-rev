package com.studentunion.incentive.application.operations;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.incentive.domain.activity.ActivityContent;
import com.studentunion.incentive.domain.activity.ActivityRepository;
import com.studentunion.incentive.domain.activity.IncentiveActivity;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;

/** 活动资料和发布决定均使用同一聚合版本。 */
@Service
@Transactional
public class ActivityAdminService {
    private final ActivityRepository activities;
    private final IncentiveConfigAudit audit;

    ActivityAdminService(ActivityRepository activities, IncentiveConfigAudit audit) {
        this.activities = activities;
        this.audit = audit;
    }

    /** 创建草稿并返回其初始版本。 */
    public IncentiveConfigRevision create(ActivityContent content) {
        return save(IncentiveActivity.draft(content), "ACTIVITY_CREATED");
    }

    /** 核对版本后整包修订活动文案与窗口。 */
    public IncentiveConfigRevision revise(UUID id, long version, ActivityContent content) {
        IncentiveActivity activity = current(id, version);
        activity.revise(content);
        return save(activity, "ACTIVITY_UPDATED");
    }

    /** 显式发布运营人员确认的活动版本。 */
    public IncentiveConfigRevision publish(UUID id, long version) {
        IncentiveActivity activity = current(id, version);
        activity.publish();
        return save(activity, "ACTIVITY_PUBLISHED");
    }

    /** 归档后活动从会员可见列表移除。 */
    public IncentiveConfigRevision archive(UUID id, long version) {
        IncentiveActivity activity = current(id, version);
        activity.archive();
        return save(activity, "ACTIVITY_ARCHIVED");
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
        audit.recordDeletion("ACTIVITY", id, reason, Map.of("title", activity.title(), "version", version));
    }

    private IncentiveActivity current(UUID id, long version) {
        IncentiveActivity activity = activities.findById(id).orElseThrow(() -> new ResourceNotFoundException("活动不存在"));
        AggregateVersions.require(activity, version);
        return activity;
    }

    private IncentiveConfigRevision save(IncentiveActivity activity, String action) {
        long version = Objects.requireNonNull(activities.save(activity).version());
        return audit.record("ACTIVITY", action, activity.id().toString(), version, Map.of("version", version));
    }
}
