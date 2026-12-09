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
            "review/reports/batch-reject,BatchReasonRequest",
            "admin/listings/batch-publish,CatalogBatchScopeRequest",
            "admin/listings/batch-unpublish,CatalogBatchReasonRequest",
            "admin/listings/batch-availability,ListingBatchAvailabilityRequest",
            "admin/listings/batch-delete,CatalogBatchReasonRequest",
            "admin/collections/batch-publish,CatalogBatchScopeRequest",
            "admin/collections/batch-unpublish,CatalogBatchScopeRequest",
            "admin/collections/batch-delete,CatalogBatchReasonRequest",
            "admin/tags/batch-status,TagBatchStatusRequest",
            "admin/tags/batch-delete,BatchReasonRequest",
            "admin/regions/cities/{cityCode}/districts/batch-status,DistrictBatchStatusRequest",
            "admin/regions/cities/{cityCode}/districts/batch-delete,BatchReasonRequest"
    })
    @DisplayName("每个批量写入口声明会话、CSRF、专用正文和承载逐项错误的 200 回执")
    void batchContract(String route, String requestSchema) {
        checkBatch(route, requestSchema, 100, "VersionedTargetUUID");
    }

    @ParameterizedTest
    @CsvSource({
            "admin/tags/batch-create,TagBatchCreateRequest,50,TagBatchCreateItem",
            "admin/regions/cities/{cityCode}/districts/batch-create,DistrictBatchCreateRequest,50,DistrictBatchCreateItem",
            "admin/regions/cities/batch-status,CityBatchStatusRequest,100,CityBatchTarget",
            "admin/regions/cities/batch-delete,CityBatchDeleteRequest,100,CityBatchTarget"
    })
    @DisplayName("使用编码的批次公布目标格式与创建或变更的数量上限")
    void codeBatch(String route, String requestSchema, int max, String itemSchema) {
        checkBatch(route, requestSchema, max, itemSchema);
    }

    private static void checkBatch(String route, String requestSchema, int max, String itemSchema) {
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
        assertThat(items.required("maxItems").asInt()).isEqualTo(max);
        assertThat(items.at("/items/$ref").asString()).isEqualTo(REF + itemSchema);
    }

    @Test
    @DisplayName("实拍删除声明档案级回执及请求级归属和版本冲突")
    void atomicMediaDeletion() {
        JsonNode operation = API.required("paths").required("/api/v1/admin/listings/{listingId}/real-shots/batch-delete").required("post");
        assertThat(operation.required("security").required(0).propertyNames()).containsExactlyInAnyOrder("MemberSession", "SpaCsrf");
        assertThat(operation.at("/responses/200/content/application~1json/schema/$ref").asString()).isEqualTo(REF + "ListingChangeResult");
        assertThat(operation.required("responses").propertyNames()).contains("400", "404", "409");
        JsonNode media = SCHEMAS.required("RealShotBatchDeleteRequest").at("/properties/mediaIds");
        assertThat(media.required("uniqueItems").asBoolean()).isTrue();
        assertThat(media.required("minItems").asInt()).isOne();
        assertThat(media.required("maxItems").asInt()).isEqualTo(50);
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
