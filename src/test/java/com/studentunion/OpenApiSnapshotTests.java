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
