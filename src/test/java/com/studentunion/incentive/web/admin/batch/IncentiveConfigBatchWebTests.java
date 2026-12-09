package com.studentunion.incentive.web.admin.batch;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.studentunion.incentive.application.operations.ActivityAdminService;
import com.studentunion.incentive.application.operations.TaskAdminService;
import com.studentunion.shared.batch.testsupport.AdminBatchWebFixture;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({ActivityBatchController.class, TaskBatchController.class})
@DisplayName("活动与任务规则的批量参数")
class IncentiveConfigBatchWebTests extends AdminBatchWebFixture {
    @MockitoBean ActivityAdminService activities;
    @MockitoBean TaskAdminService tasks;

    @ParameterizedTest
    @CsvSource({
            "activities/batch-publish,items",
            "activities/batch-archive,items",
            "activities/batch-delete,reason",
            "tasks/batch-status,enabled",
            "tasks/batch-delete,reason"
    })
    @DisplayName("各变更必须提供操作所需的版本、理由或启停状态")
    void requiresOperationFields(String path, String field) throws Exception {
        String body = field.equals("items") ? "{}" : "{\"items\":[" + TARGET + "]}";
        submit(POST, "incentives/" + path, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));

        verifyNoInteractions(activities, tasks, transactions);
    }
}
