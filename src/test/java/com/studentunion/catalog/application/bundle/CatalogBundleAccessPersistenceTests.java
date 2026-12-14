package com.studentunion.catalog.application.bundle;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.security.WithActor;

import static com.studentunion.catalog.application.bundle.BundleSamples.JPEG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers(disabledWithoutDocker = true)
@DisplayName("车库资料包入口的角色、参数与下载契约")
class CatalogBundleAccessPersistenceTests extends BundleHttpFixture {
    @Test
    @DisplayName("从管理端下载的清单模板可直接预检")
    void template() throws Exception {
        byte[] manifest = mvc.perform(get(ADMIN + "data-transfer/templates/catalog-bundle"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"manifest.json\""))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(run("manifest.json", manifest, Map.of("dryRun", "true")).failedRows()).isZero();
    }

    @Test
    @WithActor(ActorRole.REVIEWER)
    @DisplayName("仅有审核权限即使已携带 CSRF 也不能暂存实拍")
    void reviewerDenied() throws Exception {
        upload(MEMBER, "file.img", JPEG, Map.of()).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("预检参数错误时不接受任务")
    void invalidDryRun() throws Exception {
        upload(JOBS + "/imports/catalog-bundle", "file.json", JPEG, Map.of("dryRun", "maybe"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("不能将 JSON 作为导出格式")
    void noJsonExports() throws Exception {
        write(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(JOBS + "/exports"),
                object("{\"dataset\":\"users\",\"format\":\"JSON\"}")).andExpect(status().isBadRequest());
    }
}
