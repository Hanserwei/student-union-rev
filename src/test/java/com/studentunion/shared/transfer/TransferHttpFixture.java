package com.studentunion.shared.transfer;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.shared.transfer.job.TransferJobReader;
import com.studentunion.shared.web.testsupport.AdminWriteHttp;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 用真实 CSRF 握手、PostgreSQL 与独立的私有工作目录运行后台任务。 */
@TestPropertySource(properties = {"app.transfer.poll-interval=40ms", "app.transfer.fetch-size=157",
        "app.transfer.batch-size=253", "app.transfer.progress-interval=1000", "app.export.max-rows-per-sheet=1025"})
abstract class TransferHttpFixture extends AdminWriteHttp {
    static final String JOBS = ADMIN + "data-transfer/jobs";
    @TempDir
    static Path volume;
    @Autowired
    TransferJobReader jobs;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.transfer.work-directory", () -> volume.toString());
    }

    ObjectNode export(String dataset, String format, String strategy) {
        return json.createObjectNode().put("dataset", dataset).put("format", format).put("readStrategy", strategy);
    }

    UUID submit(ObjectNode request) throws Exception {
        JsonNode response = body(write(post(JOBS + "/exports"), request).andExpect(status().isAccepted()));
        assertThat(response.required("status").asString()).isEqualTo("PENDING");
        return UUID.fromString(response.required("id").asString());
    }

    ResultActions upload(MockMultipartFile file, String strategy) throws Exception {
        return upload(file, Map.of("writeStrategy", strategy));
    }

    ResultActions upload(MockMultipartFile file, Map<String, String> options) throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        MockMultipartHttpServletRequestBuilder request = multipart(JOBS + "/imports/speech-samples").file(file);
        options.forEach(request::param);
        return mvc.perform(request.cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue()));
    }

    JsonNode finished(UUID id) throws Exception {
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(50))
                .until(() -> !jobs.detail(id).status().active());
        return body(mvc.perform(get(JOBS + "/" + id)).andExpect(status().isOk()));
    }
}
