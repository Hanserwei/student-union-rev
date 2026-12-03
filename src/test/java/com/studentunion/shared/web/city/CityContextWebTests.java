package com.studentunion.shared.web.city;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static com.studentunion.shared.web.testsupport.ProblemAssertions.expectProblem;
import static com.studentunion.shared.web.testsupport.TestEndpointsController.CITY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TestEndpointsController.class, properties = "app.city-domains[CQ.EXAMPLE.TEST.]=cq")
@Import({WebSliceTestConfig.class, TestEndpointsController.class})
@DisplayName("Servlet 城市上下文")
class CityContextWebTests {

    @Autowired
    MockMvc mvc;

    @Nested
    @DisplayName("城市解析优先级")
    class Resolution {

        @Test
        @DisplayName("显式城市请求头优先于已匹配域名")
        void headerOverridesHost() throws Exception {
            mvc.perform(get(CITY).header(CITY_HEADER, "gz").with(request -> {
                request.setServerName("cq.example.test");
                return request;
            }))
                    .andExpect(status().isOk())
                    .andExpect(content().string("gz"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"cq.example.test", "CQ.EXAMPLE.TEST", "cq.example.test.", "CQ.EXAMPLE.TEST."})
        @DisplayName("域名映射忽略大小写和末尾点号")
        void normalizesMappedHost(String host) throws Exception {
            mvc.perform(get(CITY).with(request -> {
                request.setServerName(host);
                return request;
            }))
                    .andExpect(status().isOk())
                    .andExpect(content().string("cq"));
        }

        @Test
        @DisplayName("未受信任的 X-Forwarded-Host 不参与城市解析")
        void ignoresForwardedHost() throws Exception {
            mvc.perform(get(CITY).header("X-Forwarded-Host", "cq.example.test"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("cd"));
        }

        @Test
        @DisplayName("未知域名回退到配置的默认城市")
        void fallsBackToDefaultCity() throws Exception {
            mvc.perform(get(CITY).with(request -> {
                request.setServerName("unknown.example.test");
                return request;
            }))
                    .andExpect(status().isOk())
                    .andExpect(content().string("cd"));
        }
    }

    @Nested
    @DisplayName("城市输入校验")
    class InvalidInput {

        @ParameterizedTest
        @ValueSource(strings = {"CD", "", "cq-01", " cq", "abcdefghijklmnopq"})
        @DisplayName("格式错误的显式城市返回统一的 HTTP 400")
        void rejectsInvalidCity(String city) throws Exception {
            expectProblem(mvc, get(CITY).header(CITY_HEADER, city),
                    HttpStatus.BAD_REQUEST, ErrorCode.INVALID_CITY_CODE)
                    .andExpect(jsonPath("$.fieldErrors").isEmpty());

            assertThat(CityContextHolder.currentCity()).isEmpty();
        }
    }

    @Nested
    @DisplayName("请求上下文生命周期")
    class RequestLifecycle {

        @Test
        @DisplayName("正常响应后清理线程绑定的城市")
        void clearsCityAfterSuccess() throws Exception {
            mvc.perform(get(CITY).header(CITY_HEADER, "gz"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("gz"));

            assertThat(CityContextHolder.currentCity()).isEmpty();
        }

        @Test
        @DisplayName("控制器异常后仍清理线程绑定的城市")
        void clearsCityAfterFailure() throws Exception {
            expectProblem(mvc, get("/api/v1/public/test/failure/business").header(CITY_HEADER, "gz"),
                    HttpStatus.BAD_REQUEST, ErrorCode.BUSINESS_ERROR);

            assertThat(CityContextHolder.currentCity()).isEmpty();
        }
    }
}
