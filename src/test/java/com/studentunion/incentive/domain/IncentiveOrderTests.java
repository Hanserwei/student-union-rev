package com.studentunion.incentive.domain;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.incentive.domain.activity.ActivityContent;
import com.studentunion.incentive.domain.activity.ActivityPublication;
import com.studentunion.incentive.domain.activity.IncentiveActivity;
import com.studentunion.incentive.domain.task.TaskDefinition;
import com.studentunion.incentive.domain.task.TaskRule;
import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("激励配置的独立展示位置")
class IncentiveOrderTests {
    @Test
    @DisplayName("重排已发布活动只替换序号")
    void reordersPublishedActivity() {
        var content = new ActivityContent("标题", "摘要", "说明", null, Instant.EPOCH, Instant.EPOCH.plusSeconds(5));
        IncentiveActivity activity = IncentiveActivity.draft(content, 1);
        activity.publish();

        activity.reorder(9);

        assertThat(activity).extracting("sortOrder", "content", "publishStatus")
                .containsExactly(9, content, ActivityPublication.PUBLISHED);
    }

    @Test
    @DisplayName("重排已停用任务保留规则和启停决定")
    void reordersDisabledTask() {
        var rule = new TaskRule(2, 10, 1);
        TaskDefinition task = TaskDefinition.create("a", "标题", "说明", rule, false, 3);

        task.reorder(1);

        assertThat(task).extracting("sortOrder", "enabled", "rule").containsExactly(1, false, rule);
    }

    @Test
    @DisplayName("任务拒绝负序号")
    void rejectsNegativeTaskOrder() {
        TaskDefinition task = TaskDefinition.create("a", "标题", "说明", new TaskRule(2, 0, 0), true, 1);

        assertThatThrownBy(() -> task.reorder(-1)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("活动拒绝负序号")
    void rejectsNegativeActivityOrder() {
        var content = new ActivityContent("标题", "摘要", "说明", null, Instant.EPOCH, Instant.EPOCH.plusSeconds(5));
        IncentiveActivity activity = IncentiveActivity.draft(content, 0);

        assertThatThrownBy(() -> activity.reorder(-1)).isInstanceOf(BusinessException.class);
    }
}
