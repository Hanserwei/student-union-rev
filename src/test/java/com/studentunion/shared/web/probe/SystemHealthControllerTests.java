package com.studentunion.shared.web.probe;

import java.util.Objects;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.WebSliceTestConfig.NOW;
import static com.studentunion.shared.web.trace.RequestIdFilter.REQUEST_ID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SystemHealthController.class)
@Import(WebSliceTestConfig.class)
@DisplayName("公开系统探针")
class SystemHealthControllerTests {

    private static final String PING = "/api/v1/public/ping";

    @Autowired
    MockMvc mvc;

    @Nested
    @DisplayName("探针响应契约")
    class ResponseContract {

        @Test
        @DisplayName("匿名请求返回服务名、默认城市和共享时钟时间")
        void exposesPublicProbe() throws Exception {
            mvc.perform(get(PING))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.service").value("student-union-backend"))
                    .andExpect(jsonPath("$.cityCode").value("cd"))
                    .andExpect(jsonPath("$.timestamp").value(NOW.toString()));
        }
    }

    @Nested
    @DisplayName("请求追踪")
    class RequestTracking {

        @Test
        @DisplayName("服务端签发 UUID 并忽略外部请求追踪标识")
        void issuesServerRequestId() throws Exception {
            String externalId = "external-request-id";

            MvcResult result = mvc.perform(get(PING).header(REQUEST_ID_HEADER, externalId))
                    .andExpect(status().isOk())
                    .andExpect(header().exists(REQUEST_ID_HEADER))
                    .andReturn();

            String requestId = Objects.requireNonNull(result.getResponse().getHeader(REQUEST_ID_HEADER));
            assertThat(requestId).isNotEqualTo(externalId);
            assertThat(UUID.fromString(requestId).toString()).isEqualTo(requestId);
        }

        @Test
        @DisplayName("不同请求拥有独立的追踪标识")
        void usesDistinctRequestIds() throws Exception {
            MvcResult first = mvc.perform(get(PING))
                    .andExpect(status().isOk())
                    .andExpect(header().exists(REQUEST_ID_HEADER))
                    .andReturn();
            MvcResult second = mvc.perform(get(PING))
                    .andExpect(status().isOk())
                    .andExpect(header().exists(REQUEST_ID_HEADER))
                    .andReturn();

            assertThat(first.getResponse().getHeader(REQUEST_ID_HEADER))
                    .isNotEqualTo(second.getResponse().getHeader(REQUEST_ID_HEADER));
        }
    }
}
