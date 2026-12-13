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
            "review/listings/batch-verify,ListingBatchVerificationRequest",
            "review/listings/batch-revoke,BatchReasonRequest",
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
            "admin/regions/cities/{cityCode}/districts/batch-delete,BatchReasonRequest",
            "admin/users/batch-suspend,BatchReasonRequest",
            "admin/users/batch-activate,BatchReasonRequest",
            "admin/incentives/activities/batch-publish,ActivityBatchRequest",
            "admin/incentives/activities/batch-archive,ActivityBatchRequest",
            "admin/incentives/activities/batch-delete,BatchReasonRequest",
            "admin/incentives/tasks/batch-status,TaskBatchStatusRequest",
            "admin/incentives/tasks/batch-delete,BatchReasonRequest"
    })
    @DisplayName("每个批量写入口声明会话、CSRF、专用正文和承载逐项错误的 200 回执")
    void batchContract(String route, String requestSchema) {
        JsonNode items = checkBatch("post", route, requestSchema, "items", 100);
        assertThat(items.at("/items/$ref").asString()).isEqualTo(REF + "VersionedTargetUUID");
    }

    @ParameterizedTest
    @CsvSource({
            "post,admin/tags/batch-create,TagBatchCreateRequest,50,TagBatchCreateItem",
            "post,admin/regions/cities/{cityCode}/districts/batch-create,DistrictBatchCreateRequest,50,DistrictBatchCreateItem",
            "post,admin/regions/cities/batch-status,CityBatchStatusRequest,100,CityBatchTarget",
            "post,admin/regions/cities/batch-delete,CityBatchDeleteRequest,100,CityBatchTarget",
            "put,admin/incentives/tasks/{taskId}/members/batch-progress,TaskProgressBatchRequest,100,TaskProgressBatchItem",
            "put,admin/incentives/speech-samples/batch,SpeechSampleBatchRequest,200,SpeechSampleRequest",
            "post,admin/auctions/batch-activate,AuctionBatchRequest,50,VersionedTargetUUID",
            "post,admin/auctions/batch-settle,AuctionBatchRequest,50,VersionedTargetUUID",
            "post,admin/auctions/batch-cancel,AuctionBatchReasonRequest,50,VersionedTargetUUID",
            "post,admin/auctions/batch-delete,AuctionBatchReasonRequest,50,VersionedTargetUUID"
    })
    @DisplayName("各批次公布匹配操作的条目类型和资源上限")
    void typedItems(String method, String route, String requestSchema, int max, String itemSchema) {
        JsonNode items = checkBatch(method, route, requestSchema, "items", max);
        assertThat(items.at("/items/$ref").asString()).isEqualTo(REF + itemSchema);
    }

    @ParameterizedTest
    @CsvSource({
            "post,admin/media/jobs/batch-retry,MediaBatchRetryRequest,jobIds,100,uuid",
            "post,admin/system/events/batch-resubmit,EventBatchResubmissionRequest,publicationIds,100,uuid",
            "post,admin/users/batch-revoke-sessions,BatchRevokeSessionsRequest,userIds,100,uuid",
            "put,admin/users/batch-review-cities,BatchReviewCitiesRequest,userIds,100,uuid",
            "post,admin/incentives/accounts/batch-adjustments,BatchAdjustmentRequest,userIds,100,uuid",
            "post,admin/incentives/rankings/batch-settle,RankingBatchRequest,statDates,31,date"
    })
    @DisplayName("会员和统计日列表声明精确格式及去重约束")
    void distinctIds(String method, String route, String requestSchema, String field, int max, String format) {
        JsonNode items = checkBatch(method, route, requestSchema, field, max);
        assertThat(items.at("/items/format").asString()).isEqualTo(format);
        assertThat(items.required("uniqueItems").asBoolean()).isTrue();
    }

    private static JsonNode checkBatch(String method, String route, String requestSchema, String field, int max) {
        JsonNode operation = API.required("paths").required("/api/v1/" + route).required(method);
        JsonNode body = operation.required("requestBody");
        JsonNode responses = operation.required("responses");

        assertThat(operation.required("summary").asString()).isNotBlank();
        assertThat(operation.required("security").required(0).propertyNames())
                .containsExactlyInAnyOrder("MemberSession", "SpaCsrf");
        assertThat(body.required("required").asBoolean()).isTrue();
        assertThat(body.at("/content/application~1json/schema/$ref").asString()).isEqualTo(REF + requestSchema);
        assertThat(responses.propertyNames()).contains("200", "400", "401", "403").doesNotContain("404");
        assertThat(responses.has("409")).isEqualTo(route.equals("review/listings/batch-verify"));
        assertThat(responses.at("/200/content/application~1json/schema/$ref").asString())
                .isEqualTo(REF + "BatchOperationResult");
        JsonNode items = SCHEMAS.required(requestSchema).required("properties").required(field);
        assertThat(items.required("minItems").asInt()).isOne();
        assertThat(items.required("maxItems").asInt()).isEqualTo(max);
        return items;
    }

    @Test
    @DisplayName("实拍删除声明档案级回执及请求级归属和版本冲突")
    void atomicMediaDeletion() {
        JsonNode operation = API.required("paths")
                .required("/api/v1/admin/listings/{listingId}/real-shots/batch-delete").required("post");
        assertThat(operation.required("security").required(0).propertyNames())
                .containsExactlyInAnyOrder("MemberSession", "SpaCsrf");
        assertThat(operation.at("/responses/200/content/application~1json/schema/$ref").asString())
                .isEqualTo(REF + "ListingChangeResult");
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
        assertThat(target.required("required").valueStream().map(JsonNode::asString)).containsExactlyInAnyOrder("id",
                "expectedVersion");
        assertThat(target.at("/properties/id/format").asString()).isEqualTo("uuid");
        assertThat(target.at("/properties/expectedVersion/minimum").asInt()).isZero();

        JsonNode item = SCHEMAS.required("BatchItemResult").required("properties");
        assertThat(item.at("/status/$ref").asString()).isEqualTo(REF + "BatchItemStatus");
        for (String field : new String[]{"version", "errorCode", "detail"}) {
            assertThat(
                    item.required(field).required("anyOf").valueStream().map(schema -> schema.path("type").asString()))
                    .contains("null");
        }
    }

    @Test
    @DisplayName("档案批量核验明确两项必填确认、选填备注及整批冲突契约")
    void listingBatchVerification() {
        JsonNode paths = API.required("paths");
        JsonNode verify = paths.required("/api/v1/review/listings/batch-verify").required("post");
        JsonNode revoke = paths.required("/api/v1/review/listings/batch-revoke").required("post");
        JsonNode request = SCHEMAS.required("ListingBatchVerificationRequest");

        assertThat(verify.required("operationId").asString()).isEqualTo("batchVerifyReviewListings");
        assertThat(revoke.required("operationId").asString()).isEqualTo("batchRevokeReviewListings");
        assertThat(verify.at("/responses/409/content/application~1problem+json/schema/$ref").asString())
                .isEqualTo(REF + "ApiProblem");
        assertThat(request.required("required").valueStream().map(JsonNode::asString))
                .containsExactlyInAnyOrder("items", "contentLawful", "publicationAuthorized");
        assertThat(request.at("/properties/note/anyOf").valueStream().map(field -> field.path("maxLength").asInt()))
                .contains(500);
    }

    @Test
    @DisplayName("保留档案单条核验入口，报告批准仍须逐条进行")
    void individualComplianceDecisions() {
        assertThat(API.required("paths").propertyNames()).contains("/api/v1/review/reports/{id}/approve",
                "/api/v1/review/listings/{listingId}/verify")
                .doesNotContain("/api/v1/review/reports/batch-approve");
    }
}
