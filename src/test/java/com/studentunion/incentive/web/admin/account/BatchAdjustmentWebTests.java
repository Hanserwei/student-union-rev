package com.studentunion.incentive.web.admin.account;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.incentive.application.ledger.ManualAdjustmentService;
import com.studentunion.shared.batch.testsupport.AdminBatchWebFixture;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountBatchAdjustmentController.class)
@DisplayName("批量人工调账的资金输入与权限边界")
class BatchAdjustmentWebTests extends AdminBatchWebFixture {
    private static final String PATH = "incentives/accounts/batch-adjustments";
    @MockitoBean ManualAdjustmentService adjustments;

    @ParameterizedTest
    @ValueSource(strings = {"", "a b", "a\tb", "a\u0001b", "a\u00a0b", "a\u3000b", "12345678901234567890123456789012345678901"})
    @DisplayName("空键、含空白或控制字符、超过四十字符的批次键在开户前返回字段错误")
    void rejectsInvalidKey(String key) throws Exception {
        ObjectNode body = valid().put("batchIdempotencyKey", key);

        submit(POST, PATH, json.writeValueAsString(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("batchIdempotencyKey"));

        verifyNoInteractions(transactions, adjustments);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "9223372036854775808"})
    @DisplayName("金额须为可记账的正整数，拒绝截断小数或超出上限")
    void requiresPositiveIntegralAmount(String value) throws Exception {
        ObjectNode body = valid().set("amount", json.readTree(value));

        submit(POST, PATH, json.writeValueAsString(body)).andExpect(status().isBadRequest());

        verifyNoInteractions(transactions, adjustments);
    }

    @ParameterizedTest
    @ValueSource(strings = {"kind", "direction"})
    @DisplayName("不能用枚举序号选择账本或收支方向")
    void requiresLedgerNames(String field) throws Exception {
        ObjectNode body = valid().put(field, 1);

        submit(POST, PATH, json.writeValueAsString(body)).andExpect(status().isBadRequest());

        verifyNoInteractions(transactions, adjustments);
    }

    @Test
    @DisplayName("超过一百个不同会员不能开始扣款")
    void rejectsOversize() throws Exception {
        List<UUID> users = IntStream.range(0, 101).mapToObj(index -> new UUID(0, index)).toList();
        ObjectNode body = valid().set("userIds", json.valueToTree(users));

        submit(POST, PATH, json.writeValueAsString(body)).andExpect(status().isBadRequest());

        verifyNoInteractions(transactions, adjustments);
    }

    @Test
    @DisplayName("缺少 CSRF 时管理员请求在进入账务事务前被拒绝")
    void requiresCsrf() throws Exception {
        mvc.perform(adminRequest(POST, PATH, json.writeValueAsString(valid()))).andExpect(status().isForbidden());
        verifyNoInteractions(transactions, adjustments);
    }

    @Test
    @DisplayName("审核员携带合法 CSRF 仍不能调账")
    void requiresAdmin() throws Exception {
        mvc.perform(CsrfTestTokens.withToken(mvc, adminRequest(POST, PATH, json.writeValueAsString(valid())))
                        .with(user("reviewer").roles(ActorRole.REVIEWER.roleName())))
                .andExpect(status().isForbidden());
        verifyNoInteractions(transactions, adjustments);
    }

    private ObjectNode valid() {
        ObjectNode body = json.createObjectNode().put("batchIdempotencyKey", "settlement")
                .put("kind", "POINTS").put("direction", "CREDIT").put("amount", 1).put("reason", "批量订正");
        body.putArray("userIds").add(ID.toString());
        return body;
    }
}
