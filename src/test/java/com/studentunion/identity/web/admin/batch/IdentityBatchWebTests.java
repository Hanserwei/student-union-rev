package com.studentunion.identity.web.admin.batch;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.studentunion.identity.application.admin.IdentityGovernanceService;
import com.studentunion.shared.batch.testsupport.AdminBatchWebFixture;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IdentityBatchController.class)
@DisplayName("批量治理在修改第一个账号前校验请求")
class IdentityBatchWebTests extends AdminBatchWebFixture {
    @MockitoBean IdentityGovernanceService governance;

    @ParameterizedTest
    @ValueSource(strings = {"suspend", "activate"})
    @DisplayName("批量状态治理的空白理由直接返回字段错误")
    void requiresReason(String action) throws Exception {
        submit(POST, "users/batch-" + action, """
                {"reason":"  ","items":[%s]}
                """.formatted(TARGET)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"));

        verifyNoInteractions(governance, transactions);
    }

    @Test
    @DisplayName("同一会员的全部会话不能在同批中重复吊销")
    void rejectsDuplicateUsers() throws Exception {
        submit(POST, "users/batch-revoke-sessions", """
                {"reason":"设备复核","userIds":["%s","%s"]}
                """.formatted(ID, ID)).andExpect(status().isBadRequest());

        verifyNoInteractions(governance, transactions);
    }

    @Test
    @DisplayName("小数版本不能截断成有效版本执行停用")
    void rejectsFractionalVersion() throws Exception {
        submit(POST, "users/batch-suspend", """
                {"reason":"复核","items":[{"id":"%s","expectedVersion":0.5}]}
                """.formatted(ID)).andExpect(status().isBadRequest());

        verifyNoInteractions(governance, transactions);
    }

    @Test
    @DisplayName("公共城市中存在停用站点时整批返回 400")
    void rejectsDisabledCityBeforeItems() throws Exception {
        doThrow(new BusinessException("授权城市必须存在且已启用"))
                .when(governance).requireEnabledCities(Set.of(new CityCode("off")));

        submit(PUT, "users/batch-review-cities", """
                {"reason":"岗位调整","cityCodes":["off"],"userIds":["%s"]}
                """.formatted(ID)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BUSINESS_ERROR"));

        verifyNoInteractions(transactions);
    }

    @Test
    @DisplayName("城市代码格式错误时返回 400 并保留旧授权")
    void rejectsInvalidCode() throws Exception {
        submit(PUT, "users/batch-review-cities", """
                {"reason":"岗位调整","cityCodes":["INVALID"],"userIds":["%s"]}
                """.formatted(ID)).andExpect(status().isBadRequest());
        verifyNoInteractions(governance, transactions);
    }
}
