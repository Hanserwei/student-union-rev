package com.studentunion.catalog.application.bundle;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.apache.fesod.sheet.FesodSheet;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import com.studentunion.shared.export.AdminExportResponses;
import com.studentunion.shared.transfer.job.TransferJobReader;
import com.studentunion.shared.transfer.job.TransferJobView;
import com.studentunion.shared.transfer.job.TransferStatus;
import com.studentunion.shared.web.testsupport.AdminWriteHttp;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 模拟站内身份，使用真实安全链、临时媒体目录、传输队列和独立 PostgreSQL。 */
@Sql(statements = {"TRUNCATE city, tag_group, admin_audit_log, catalog_staged_member_media CASCADE",
        "INSERT INTO city(code,name,site_domain) VALUES ('cd','成都','cd.example.org')"})
abstract class BundleHttpFixture extends AdminWriteHttp {
    static final String JOBS = ADMIN + "data-transfer/jobs";
    static final String MEMBER = ADMIN + "listings/import-media/member";
    static final String ACTOR = "00000000-0000-0000-0000-000000000001";

    @TempDir
    static Path volume;
    @Autowired
    TransferJobReader jobs;

    @DynamicPropertySource
    static void roots(DynamicPropertyRegistry properties) {
        properties.add("app.transfer.work-directory", () -> volume.resolve("transfer").toString());
        properties.add("app.transfer.poll-interval", () -> "30ms");
        properties.add("app.catalog.member-media-root", () -> volume.resolve("members").toString());
        properties.add("app.media.public-storage.local-root", () -> volume.resolve("public").toString());
    }

    ResultActions upload(String endpoint, String name, byte[] data, Map<String, String> options) throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        var file = new MockMultipartFile("file", name, "application/octet-stream", data);
        var request = multipart(endpoint).file(file).cookie(token)
                .header(CsrfTestTokens.HEADER_NAME, token.getValue()).header(CITY_HEADER, "ignored!");
        options.forEach(request::param);
        return mvc.perform(request);
    }

    JsonNode stage(byte[] data) throws Exception {
        return body(upload(MEMBER, "private.img", data, Map.of()).andExpect(status().isCreated()));
    }

    TransferJobView run(String name, byte[] data, Map<String, String> options) throws Exception {
        JsonNode submitted = body(
                upload(JOBS + "/imports/catalog-bundle", name, data, options).andExpect(status().isAccepted()));
        UUID id = UUID.fromString(submitted.required("id").asString());
        await().atMost(Duration.ofSeconds(45)).pollInterval(Duration.ofMillis(40))
                .until(() -> !jobs.detail(id).status().active());
        TransferJobView result = jobs.detail(id);
        assertThat(result.status()).as("任务结果 %s", result).isEqualTo(TransferStatus.SUCCEEDED);
        return result;
    }

    List<Map<Integer, String>> errors(TransferJobView job) throws Exception {
        byte[] bytes = mvc.perform(get(JOBS + "/" + job.id() + "/errors"))
                .andExpect(status().isOk()).andExpect(content().contentType(AdminExportResponses.XLSX))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn().getResponse().getContentAsByteArray();
        return FesodSheet.read(new ByteArrayInputStream(bytes)).headRowNumber(0).sheet(0).doReadSync();
    }

    long count(String sql) { return jdbc.sql(sql).query(Long.class).single(); }

    long files(String directory) throws IOException {
        Path root = volume.resolve(directory);
        if (Files.notExists(root))
            return 0;
        try (var paths = Files.walk(root)) {
            return paths.filter(Files::isRegularFile).count();
        }
    }
}
