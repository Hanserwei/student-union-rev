package com.studentunion;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("前端交付的 OpenAPI 3.1 快照")
class OpenApiSnapshotTests {
    private static final JsonNode PATHS = JsonMapper.builder().build()
            .readTree(Path.of("docs", "openapi-v1.json").toFile()).required("paths");

    @Test
    @DisplayName("全部 HTTP 操作均有唯一且无自动数字后缀的标识")
    void stableOperationIds() {
        Set<String> ids = new HashSet<>();
        for (Map.Entry<String, JsonNode> path : PATHS.properties()) {
            for (Map.Entry<String, JsonNode> entry : path.getValue().properties()) {
                if (Set.of("get", "post", "put", "patch", "delete", "head", "options", "trace").contains(entry.getKey())) {
                    String id = entry.getValue().required("operationId").asString();
                    assertThat(id).as("%s %s", entry.getKey(), path.getKey()).isNotBlank().doesNotMatch(".*_[0-9]+$");
                    assertThat(ids.add(id)).as("operationId %s 唯一", id).isTrue();
                }
            }
        }
        assertThat(ids).contains("pending");
    }

    @ParameterizedTest
    @CsvSource({
            "/api/v1/public/listings,tagIds",
            "/api/v1/auctions/{auctionId}/bids,beforeAmount",
            "/api/v1/review/reports,complianceStatus",
            "/api/v1/admin/reports,hasEvidence"
    })
    @DisplayName("查询集合、游标、状态和布尔筛选可分别省略")
    void optionalQueryParameter(String path, String name) {
        JsonNode parameters = PATHS.required(path).required("get").required("parameters");

        assertThat(parameters.values()).filteredOn(field -> field.required("name").asString().equals(name))
                .singleElement().satisfies(field -> {
                    assertThat(field.required("in").asString()).isEqualTo("query");
                    assertThat(field.required("required").asBoolean()).isFalse();
                });
    }

    @Test
    @DisplayName("实拍上传表单允许省略缩略图和城市，原件及版本仍必填")
    void optionalUploadFields() {
        JsonNode form = PATHS.required("/api/v1/admin/listings/{listingId}/real-shots").required("post")
                .required("requestBody").required("content").required("multipart/form-data").required("schema");

        assertThat(form.required("properties").propertyNames()).contains("thumbnail", "cityCode");
        assertThat(form.required("required").valueStream().map(JsonNode::asString))
                .containsExactlyInAnyOrder("expectedVersion", "file", "mediaType", "sortOrder");
    }

    @Test
    @DisplayName("独立公开上传使用管理会话和 CSRF，表单仅强制提交主文件与媒体类型")
    void publicUploadContract() {
        JsonNode path = PATHS.required("/api/v1/admin/media/public");
        assertThat(path.has("parameters")).isFalse();
        JsonNode post = path.required("post");
        assertThat(post.required("security").required(0).propertyNames()).containsExactlyInAnyOrder("MemberSession", "SpaCsrf");
        assertThat(post.required("responses").propertyNames()).contains("201", "400", "401", "403", "409", "413", "503");
        JsonNode body = post.required("requestBody");
        assertThat(body.required("required").asBoolean()).isTrue();
        JsonNode form = body.required("content").required("multipart/form-data").required("schema");

        assertThat(form.required("required").valueStream().map(JsonNode::asString))
                .containsExactlyInAnyOrder("file", "mediaType");
        assertThat(form.required("properties").required("thumbnail").required("format").asString()).isEqualTo("binary");
        assertThat(form.required("properties").required("usage").required("default").asString()).isEqualTo("LISTING_PUBLIC");
    }

    @ParameterizedTest
    @CsvSource({
            "/api/v1/review/cities/{cityCode}/listings/{listingId}/real-shots/{mediaId}/{variant},video/mp4",
            "/api/v1/review/cities/{cityCode}/reports/{reportId}/evidences/{assetId}/content,image/png"
    })
    @DisplayName("显式城市预览仅声明会话认证并支持完整和 Range 字节响应")
    void binaryPreviews(String path, String mediaType) {
        JsonNode item = PATHS.required(path);
        assertThat(item.has("parameters")).isFalse();
        JsonNode operation = item.required("get");
        assertThat(operation.required("security").required(0).propertyNames()).containsExactly("MemberSession");
        for (String status : Set.of("200", "206")) {
            JsonNode response = operation.required("responses").required(status);
            assertThat(response.required("content").required(mediaType).required("schema").required("format").asString())
                    .isEqualTo("binary");
        }
    }
}
