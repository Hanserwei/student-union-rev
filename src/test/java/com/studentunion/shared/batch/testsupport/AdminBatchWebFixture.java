package com.studentunion.shared.batch.testsupport;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** 批量入口的 MVC 切片保留生产安全链、参数校验与整批预检，以事务管理器替身观察是否开始写入。 */
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class, BatchExecutionSupport.class})
public abstract class AdminBatchWebFixture {
    protected static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    protected static final String TARGET = "{\"id\":\"" + ID + "\",\"expectedVersion\":0}";
    @Autowired protected MockMvc mvc;
    @Autowired protected JsonMapper json;
    @MockitoBean protected PlatformTransactionManager transactions;

    @BeforeEach
    void independentTransactions() {
        when(transactions.getTransaction(any())).thenAnswer(_ -> new SimpleTransactionStatus());
    }

    /** 携带管理员身份与服务端签发的 CSRF 凭据，将请求送到实际映射。 */
    protected ResultActions submit(HttpMethod method, String path, String body) throws Exception {
        return mvc.perform(CsrfTestTokens.withToken(mvc, adminRequest(method, path, body)));
    }

    /** 路径相对管理端根路径，调用方可直接检查缺失 CSRF 时的行为。 */
    protected MockHttpServletRequestBuilder adminRequest(HttpMethod method, String path, String body) {
        return request(method, "/api/v1/admin/" + path)
                .with(user("00000000-0000-0000-0000-000000000001").roles(ActorRole.ADMIN.roleName()))
                .contentType("application/json").content(body);
    }
}
