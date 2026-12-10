package com.studentunion.incentive.persistence.operations;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.incentive.application.IncentiveAudit;
import com.studentunion.shared.order.testsupport.OrderEndpoint;
import com.studentunion.shared.order.testsupport.OrderEndpointContract;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(statements = {
        "TRUNCATE incentive_task, incentive_activity, admin_audit_log CASCADE"
})
@DisplayName("活动与任务展示顺序")
class IncentiveOrderPersistenceTests extends OrderEndpointContract {
    private static final OrderEndpoint ACTIVITIES = new OrderEndpoint("incentive_activity", "incentives/activities",
            "incentives/activities/order", IncentiveAudit.ACTIVITIES_REORDERED.code(), """
                {"title":"{name}","summary":"摘要","body":"活动说明","startsAt":"2026-01-01T00:00:00Z",
                "endsAt":"2027-01-01T00:00:00Z"}
                """, "{}");
    private static final OrderEndpoint TASKS = new OrderEndpoint("incentive_task", "incentives/tasks",
            "incentives/tasks/order", IncentiveAudit.TASKS_REORDERED.code(), """
                {"code":"{name}","title":"任务","description":"任务说明","targetValue":2}
                """, "{}");

    static List<OrderEndpoint> endpoints() {
        return List.of(ACTIVITIES, TASKS);
    }

    @Test
    @DisplayName("后台活动列表优先按展示顺序，其次按创建时间倒序")
    void readsActivityOrder() throws Exception {
        ObjectNode older = createItem(ACTIVITIES, "aa", 1);
        ObjectNode newer = createItem(ACTIVITIES, "bb", 1);
        createItem(ACTIVITIES, "cc", 8);

        mvc.perform(get(ADMIN + ACTIVITIES.resource())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(newer.required("id").asString()))
                .andExpect(jsonPath("$.items[1].id").value(older.required("id").asString()));
    }
}
