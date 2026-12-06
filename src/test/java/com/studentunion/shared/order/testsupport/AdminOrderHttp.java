package com.studentunion.shared.order.testsupport;

import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;

/** 由每个测试类持有独立数据库。请求使用真实的安全链和业务事务，以便直接断言提交或回滚结果。 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ActiveProfiles("test")
@WithMockUser(username = "00000000-0000-0000-0000-000000000001", roles = "ADMIN")
public abstract class AdminOrderHttp {
    protected static final String ADMIN = "/api/v1/admin/";
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired protected MockMvc mvc;
    @Autowired protected JsonMapper json;
    @Autowired protected JdbcClient jdbc;

    /** 从公开握手取得本次写请求使用的 CSRF 凭据。 */
    protected ResultActions write(MockHttpServletRequestBuilder request, JsonNode body) throws Exception {
        Cookie cookie = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        return mvc.perform(request.cookie(cookie).header(CsrfTestTokens.HEADER_NAME, cookie.getValue())
                .contentType("application/json").content(json.writeValueAsBytes(body)));
    }

    /** 读取由资源专用表单构造的样本对象。 */
    protected ObjectNode object(String fields) {
        return (ObjectNode) json.readTree(fields);
    }

    /** 读取请求已验证状态后的响应。 */
    protected JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }
}
