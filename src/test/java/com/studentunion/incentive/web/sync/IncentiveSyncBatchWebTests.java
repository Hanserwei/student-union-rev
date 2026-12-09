package com.studentunion.incentive.web.sync;

import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.incentive.application.IncentiveSyncService;
import com.studentunion.shared.batch.testsupport.AdminBatchWebFixture;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IncentiveSyncBatchController.class)
@DisplayName("可信同步批次的结构预检")
class IncentiveSyncBatchWebTests extends AdminBatchWebFixture {
    private static final String SPEECH = "incentives/speech-samples/batch";
    private static final String TASK = "incentives/tasks/" + ID + "/members/batch-progress";
    @MockitoBean IncentiveSyncService sync;

    @Test
    @DisplayName("同一 Telegram 用户同一天的两份不同快照使整批返回 400")
    void rejectsDuplicateSpeechKey() throws Exception {
        ObjectNode body = json.createObjectNode();
        body.putArray("items").add(sample(9)).add(sample(9).put("messageCount", 99));

        submit(PUT, SPEECH, json.writeValueAsString(body)).andExpect(status().isBadRequest());

        verifyNoInteractions(sync, transactions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"telegramUserId", "messageCount"})
    @DisplayName("采样标识和发言数含小数时不能截断到其他会员或条数")
    void requiresIntegralSamples(String field) throws Exception {
        ObjectNode body = json.createObjectNode();
        body.putArray("items").add(sample(9).put(field, 9.5));

        submit(PUT, SPEECH, json.writeValueAsString(body)).andExpect(status().isBadRequest());

        verifyNoInteractions(sync, transactions);
    }

    @Test
    @DisplayName("二百零一条不同采样超过单次补录上限")
    void rejectsOversizeSpeech() throws Exception {
        ObjectNode body = json.createObjectNode();
        ArrayNode items = body.putArray("items");
        IntStream.rangeClosed(1, 201).forEach(id -> items.add(sample(id)));

        submit(PUT, SPEECH, json.writeValueAsString(body)).andExpect(status().isBadRequest());

        verifyNoInteractions(sync, transactions);
    }

    @Test
    @DisplayName("同一会员在同一任务出现两次时不会开始同步")
    void rejectsDuplicateOwner() throws Exception {
        submit(PUT, TASK, """
                {"items":[{"userId":"%s","observedValue":1},{"userId":"%s","observedValue":2}]}
                """.formatted(ID, ID)).andExpect(status().isBadRequest());

        verifyNoInteractions(sync, transactions);
    }

    @Test
    @DisplayName("负累计进度不能进入任务用例")
    void rejectsNegativeProgress() throws Exception {
        submit(PUT, TASK, """
                {"items":[{"userId":"%s","observedValue":-1}]}
                """.formatted(ID)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].observedValue"));

        verifyNoInteractions(sync, transactions);
    }

    private ObjectNode sample(long telegramId) {
        return json.createObjectNode().put("telegramUserId", telegramId).put("statDate", "2026-06-01")
                .put("messageCount", 3).put("sampledAt", "2026-06-01T11:00:00Z");
    }
}
