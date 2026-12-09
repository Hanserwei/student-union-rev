package com.studentunion;

import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("逐项批量操作的 OpenAPI 交付契约")
class BatchOpenApiSnapshotTests {
    private static final JsonNode API = JsonMapper.builder().build().readTree(Path.of("docs/openapi-v1.json").toFile());
    private static final JsonNode SCHEMAS = API.required("components").required("schemas");
    private static final String REF = "#/components/schemas/";

    @ParameterizedTest
    @CsvSource({
            "admin/content/notices/batch-status,BatchNoticeStatusRequest",
            "admin/content/notices/batch-delete,BatchReasonRequest",
            "admin/content/announcements/batch-publish,BatchContentPublishRequest",
            "admin/content/announcements/batch-unpublish,BatchContentScopeRequest",
            "admin/content/announcements/batch-pin,BatchPinRequest",
            "admin/content/announcements/batch-delete,BatchReasonRequest",
            "admin/content/entertainments/batch-publish,BatchContentPublishRequest",
            "admin/content/entertainments/batch-unpublish,BatchContentScopeRequest",
            "admin/content/entertainments/batch-featured,BatchEntertainmentFeatureRequest",
            "admin/content/entertainments/batch-delete,BatchReasonRequest",
            "admin/content/faqs/batch-publish,BatchContentScopeRequest",
            "admin/content/faqs/batch-unpublish,BatchContentScopeRequest",
            "admin/content/faqs/batch-delete,BatchReasonRequest",
            "admin/reports/batch-pin,BatchPinRequest",
            "review/reports/batch-reject,BatchReasonRequest"
    })
    @DisplayName("每个批量写入口声明会话、CSRF、专用正文和承载逐项错误的 200 回执")
    void batchContract(String route, String requestSchema) {
        JsonNode operation = API.required("paths").required("/api/v1/" + route).required("post");
        JsonNode body = operation.required("requestBody");
        JsonNode responses = operation.required("responses");

        assertThat(operation.required("summary").asString()).isNotBlank();
        assertThat(operation.required("security").required(0).propertyNames()).containsExactlyInAnyOrder("MemberSession", "SpaCsrf");
        assertThat(body.required("required").asBoolean()).isTrue();
        assertThat(body.at("/content/application~1json/schema/$ref").asString()).isEqualTo(REF + requestSchema);
        assertThat(responses.propertyNames()).contains("200", "400", "401", "403").doesNotContain("404", "409");
        assertThat(responses.at("/200/content/application~1json/schema/$ref").asString()).isEqualTo(REF + "BatchOperationResult");
        JsonNode items = SCHEMAS.required(requestSchema).at("/properties/items");
        assertThat(items.required("minItems").asInt()).isOne();
        assertThat(items.required("maxItems").asInt()).isEqualTo(100);
        assertThat(items.at("/items/$ref").asString()).isEqualTo(REF + "VersionedTargetUUID");
    }

    @Test
    @DisplayName("目标要求 UUID 与已读版本，回执保留状态及可空的版本和错误字段")
    void targetAndResultTypes() {
        JsonNode target = SCHEMAS.required("VersionedTargetUUID");
        assertThat(target.required("required").valueStream().map(JsonNode::asString)).containsExactlyInAnyOrder("id", "expectedVersion");
        assertThat(target.at("/properties/id/format").asString()).isEqualTo("uuid");
        assertThat(target.at("/properties/expectedVersion/minimum").asInt()).isZero();

        JsonNode item = SCHEMAS.required("BatchItemResult").required("properties");
        assertThat(item.at("/status/$ref").asString()).isEqualTo(REF + "BatchItemStatus");
        for (String field : new String[]{"version", "errorCode", "detail"}) {
            assertThat(item.required(field).required("anyOf").valueStream().map(schema -> schema.path("type").asString()))
                    .contains("null");
        }
    }

    @Test
    @DisplayName("报告通过和档案核验保留逐条人工入口")
    void individualComplianceDecisions() {
        assertThat(API.required("paths").propertyNames()).contains("/api/v1/review/reports/{id}/approve",
                "/api/v1/review/listings/{listingId}/verify")
                .doesNotContain("/api/v1/review/reports/batch-approve", "/api/v1/review/listings/batch-verify");
    }
}
