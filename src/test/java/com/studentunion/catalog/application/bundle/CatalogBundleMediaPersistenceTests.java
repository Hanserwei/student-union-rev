package com.studentunion.catalog.application.bundle;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

import com.studentunion.catalog.application.bundle.media.MemberMediaStagingService;
import com.studentunion.shared.transfer.job.TransferJobView;

import static com.studentunion.catalog.application.bundle.BundleSamples.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DisplayName("静默暂存、原子认领与资料包媒体补偿")
class CatalogBundleMediaPersistenceTests extends BundleHttpFixture {
    @Autowired
    MemberMediaStagingService staging;

    @Test
    @DisplayName("公开回执与实拍暂存可先预检再认领，复用原件且不能第二次认领")
    void claimsOnce() throws Exception {
        JsonNode cover = body(upload(ADMIN + "media/public", "public.img", JPEG, Map.of("mediaType", "IMAGE"))
                .andExpect(status().isCreated()));
        JsonNode staged = stage(MP4);
        String id = staged.required("stagedMediaId").asString();
        assertThat(staged.required("mediaType").asString()).isEqualTo("VIDEO");
        assertThat(staged.required("sha256").asString()).isEqualTo(HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(MP4)));
        String row = """
                {"displayCode":"CLI-A","stageName":"甲","media":[{"declaredType":"IMAGE","publicUrl":"%s"},
                 {"stagedMemberMediaId":"%s"}]}
                """.formatted(cover.required("url").asString(), id);
        byte[] data = manifest(row).getBytes(UTF_8);

        assertThat(run("manifest.json", data, Map.of("dryRun", "true")).failedRows()).isZero();
        assertThat(count("SELECT count(*) FROM catalog_staged_member_media")).isOne();
        TransferJobView result = run("manifest.json", data, Map.of());

        assertThat(result.failedRows()).isZero();
        assertThat(count("SELECT count(*) FROM catalog_staged_member_media")).isZero();
        assertThat(count("SELECT count(*) FROM listing_media WHERE access_level='PUBLIC'")).isOne();
        assertThat(jdbc.sql("SELECT id FROM listing_media WHERE access_level='MEMBER_ONLY' AND url IS NULL")
                .query(UUID.class).single()).isEqualTo(UUID.fromString(id));
        assertThat(volume.resolve("members").resolve(id).resolve("original.mp4")).hasBinaryContent(MP4);
        assertThat(run("manifest.json", manifest(row.replace("CLI-A", "CLI-B")).getBytes(UTF_8), Map.of())
                .failedRows()).isOne();
    }

    @Test
    @DisplayName("实际数据库拒绝整行后清理新写公开和私有原件，既有暂存恢复为可认领")
    void databaseRollback() throws Exception {
        String id = stage(MP4).required("stagedMediaId").asString();
        long publicFiles = files("public");
        long memberFiles = files("members");
        byte[] input = archive(manifest("""
                {"displayCode":"DENIED","stageName":"模拟冲突","media":[
                    {"bundlePath":"assets/cover.img"},{"bundlePath":"assets/clip.img"},
                    {"stagedMemberMediaId":"%s"}]},
                {"displayCode":"OK","stageName":"保留有效行"}
                """.formatted(id)));
        jdbc.sql("ALTER TABLE listing ADD CONSTRAINT reject_test_row CHECK (display_code <> 'DENIED')").update();

        TransferJobView job;
        try {
            job = run("input.zip", input, Map.of());
        } finally {
            jdbc.sql("ALTER TABLE listing DROP CONSTRAINT reject_test_row").update();
        }

        assertThat(job.failedRows()).isOne();
        assertThat(count("SELECT count(*) FROM listing WHERE display_code='OK'")).isOne();
        assertThat(count("SELECT count(*) FROM listing_media")).isZero();
        assertThat(files("public")).isEqualTo(publicFiles);
        assertThat(files("members")).isEqualTo(memberFiles);
        assertThat(count("SELECT count(*) FROM catalog_staged_member_media")).isOne();
        assertThat(volume.resolve("members").resolve(id).resolve("original.mp4")).hasBinaryContent(MP4);
        byte[] retry = manifest("""
                {"displayCode":"DENIED","stageName":"恢复后重试","media":[{"stagedMemberMediaId":"%s"}]}
                """.formatted(id)).getBytes(UTF_8);
        assertThat(run("retry.json", retry, Map.of()).failedRows()).isZero();
        assertThat(count("SELECT count(*) FROM catalog_staged_member_media")).isZero();
    }

    @Test
    @DisplayName("其他管理员不能绑定暂存件，过期后清理器回收实物与登记")
    void ownerAndExpiry() throws Exception {
        String id = stage(JPEG).required("stagedMediaId").asString();
        Path original = volume.resolve("members").resolve(id).resolve("original.jpg");
        jdbc.sql("UPDATE catalog_staged_member_media SET created_by = gen_random_uuid()").update();
        byte[] data = manifest("""
                {"displayCode":"A","stageName":"草稿","media":[{"accessLevel":"MEMBER_ONLY","stagedMemberMediaId":"%s"}]}
                """.formatted(id)).getBytes(UTF_8);

        TransferJobView job = run("manifest.json", data, Map.of());

        assertThat(job.failedRows()).isOne();
        assertThat(original).exists();
        jdbc.sql("UPDATE catalog_staged_member_media SET expires_at = now() - interval '1 minute'").update();
        staging.purgeExpired();
        assertThat(original).doesNotExist();
        assertThat(count("SELECT count(*) FROM catalog_staged_member_media")).isZero();
    }

    @Test
    @DisplayName("显式覆盖 ALL_PUBLIC 时视频也可公开，单项会员级别始终优先")
    void explicitAccess() throws Exception {
        byte[] input = archive(manifest("""
                {"displayCode":"A","stageName":"示例","media":[
                    {"bundlePath":"assets/clip.img"},{"accessLevel":"MEMBER_ONLY","bundlePath":"assets/cover.img"}]}
                """));

        TransferJobView job = run("a.zip", input, Map.of("mediaPolicy", "ALL_PUBLIC"));

        assertThat(job.failedRows()).isZero();
        assertThat(count("SELECT count(*) FROM listing_media WHERE access_level='MEMBER_ONLY' AND media_type='IMAGE'"))
                .isOne();
        assertThat(count("SELECT count(*) FROM listing_media WHERE access_level='PUBLIC' AND url LIKE '%.mp4'"))
                .isOne();
    }
}
