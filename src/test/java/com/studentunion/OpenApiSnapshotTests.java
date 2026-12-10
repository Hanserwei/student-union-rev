package com.studentunion;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
                if (Set.of("get", "post", "put", "patch", "delete", "head", "options", "trace")
                        .contains(entry.getKey())) {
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
            "/api/v1/admin/reports,hasEvidence",
            "/api/v1/admin/referrals,q",
            "/api/v1/admin/auctions/qualifications,q",
            "/api/v1/admin/incentives/rankings/{statDate},q"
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

    @ParameterizedTest
    @ValueSource(strings = {"audit-logs", "media/audit-logs", "referrals", "auctions/qualifications",
            "incentives/rankings/{statDate}", "users", "listings"})
    @DisplayName("附件沿用列表筛选参数，显式声明默认 CSV、可选 XLSX 与独立的错误媒体类型")
    void exportContract(String path) {
        String resource = "/api/v1/admin/" + path;
        JsonNode list = PATHS.required(resource).required("get");
        JsonNode export = PATHS.required(resource + "/export").required("get");
        JsonNode ok = export.at("/responses/200");

        JsonNode parameters = export.required("parameters");
        assertThat(parameters.values()).filteredOn(p -> !p.required("name").asString().equals("format"))
                .containsExactlyElementsOf(
                        list.required("parameters").valueStream().filter(p -> !Set.of("page", "size")
                                .contains(p.required("name").asString())).toList());
        assertThat(parameters.values()).filteredOn(p -> p.required("name").asString().equals("format"))
                .singleElement().satisfies(format -> {
                    assertThat(format.required("in").asString()).isEqualTo("query");
                    assertThat(format.required("required").asBoolean()).isFalse();
                    assertThat(format.at("/schema/default").asString()).isEqualTo("csv");
                    assertThat(format.at("/schema/enum").valueStream().map(JsonNode::asString)).containsExactly("csv",
                            "xlsx");
                });
        assertThat(export.required("security")).isEqualTo(list.required("security"));
        assertThat(ok.required("content").required("text/csv").at("/schema/format").asString()).isEqualTo("binary");
        assertThat(ok.required("content").required("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .at("/schema/format").asString()).isEqualTo("binary");
        assertThat(ok.required("headers").propertyNames()).contains("Content-Disposition", "Cache-Control",
                "X-Content-Type-Options");
        assertThat(export.at("/responses/400/content").propertyNames()).containsExactly("application/problem+json");
    }

    @ParameterizedTest
    @CsvSource({
            "regions/cities/{cityCode},deleteAdminCity",
            "regions/cities/{cityCode}/districts/{districtId},deleteAdminDistrict",
            "listings/{listingId},deleteAdminListing",
            "tag-groups/{groupId},deleteAdminTagGroup",
            "tags/{tagId},deleteAdminTag",
            "collections/{collectionId},deleteAdminCollection",
            "content/notices/{id},deleteAdminNotice",
            "content/announcements/{id},deleteAdminAnnouncement",
            "content/entertainments/{id},deleteAdminEntertainment",
            "content/faqs/{id},deleteAdminFaq",
            "incentives/activities/{id},deleteAdminActivity",
            "incentives/tasks/{id},deleteAdminTask",
            "auctions/{auctionId},deleteAdminAuction"
    })
    @DisplayName("受控删除要求已认证的 CSRF 写入及 JSON 正文，成功后返回空响应")
    void controlledDelete(String path, String id) {
        JsonNode resource = PATHS.required("/api/v1/admin/" + path);
        JsonNode operation = resource.required("delete");
        assertThat(operation.required("operationId").asString()).isEqualTo(id);
        assertThat(operation.required("security").required(0).propertyNames())
                .containsExactlyInAnyOrder("MemberSession", "SpaCsrf");
        JsonNode body = operation.required("requestBody");
        assertThat(body.required("required").asBoolean()).isTrue();
        assertThat(body.required("content").propertyNames()).contains("application/json");
        assertThat(operation.required("parameters").valueStream().map(field -> field.required("name").asString()))
                .doesNotContain("reason", "expectedVersion", "X-City-Code");
        JsonNode responses = operation.required("responses");
        assertThat(responses.propertyNames()).contains("204", "400", "401", "403", "404", "409", "500");
        assertThat(responses.required("204").has("content")).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "regions/cities/order,reorderAdminCities",
            "regions/cities/{cityCode}/districts/order,reorderAdminDistricts",
            "tag-groups/order,reorderAdminTagGroups",
            "tag-groups/{groupId}/tags/order,reorderAdminTags",
            "collections/order,reorderAdminCollections",
            "listings/{listingId}/real-shots/order,reorderListingRealShots",
            "content/notices/order,reorderAdminNotices",
            "content/faqs/order,reorderAdminFaqs",
            "content/announcements/pin-order,reorderPinnedAdminAnnouncements",
            "incentives/activities/order,reorderAdminActivities",
            "incentives/tasks/order,reorderAdminTasks"
    })
    @DisplayName("批量排序契约声明管理会话、CSRF、必填正文及原子失败状态")
    void atomicOrder(String path, String operationId) {
        JsonNode operation = PATHS.required("/api/v1/admin/" + path).required("patch");

        assertThat(operation.required("operationId").asString()).isEqualTo(operationId);
        assertThat(operation.required("security").required(0).propertyNames())
                .containsExactlyInAnyOrder("MemberSession", "SpaCsrf");
        assertThat(operation.required("requestBody").required("required").asBoolean()).isTrue();
        assertThat(operation.required("responses").propertyNames()).contains("200", "400", "401", "403", "404", "409");
    }

    @Test
    @DisplayName("实拍上传表单允许省略缩略图、城市及展示序号")
    void optionalUploadFields() {
        JsonNode form = PATHS.required("/api/v1/admin/listings/{listingId}/real-shots").required("post")
                .required("requestBody").required("content").required("multipart/form-data").required("schema");

        assertThat(form.required("properties").propertyNames()).contains("thumbnail", "cityCode", "sortOrder");
        assertThat(form.required("required").valueStream().map(JsonNode::asString))
                .containsExactlyInAnyOrder("expectedVersion", "file", "mediaType");
    }

    @Test
    @DisplayName("独立公开上传使用管理会话和 CSRF，表单仅强制提交主文件与媒体类型")
    void publicUploadContract() {
        JsonNode path = PATHS.required("/api/v1/admin/media/public");
        assertThat(path.has("parameters")).isFalse();
        JsonNode post = path.required("post");
        assertThat(post.required("security").required(0).propertyNames()).containsExactlyInAnyOrder("MemberSession",
                "SpaCsrf");
        assertThat(post.required("responses").propertyNames()).contains("201", "400", "401", "403", "409", "413",
                "503");
        JsonNode body = post.required("requestBody");
        assertThat(body.required("required").asBoolean()).isTrue();
        JsonNode form = body.required("content").required("multipart/form-data").required("schema");

        assertThat(form.required("required").valueStream().map(JsonNode::asString))
                .containsExactlyInAnyOrder("file", "mediaType");
        assertThat(form.required("properties").required("thumbnail").required("format").asString()).isEqualTo("binary");
        assertThat(form.required("properties").required("usage").required("default").asString())
                .isEqualTo("LISTING_PUBLIC");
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
            assertThat(
                    response.required("content").required(mediaType).required("schema").required("format").asString())
                    .isEqualTo("binary");
        }
    }
}
