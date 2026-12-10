package com.studentunion.catalog.web.admin.listing;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.shared.web.testsupport.AdminWriteHttp;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql("/catalog/real-shot-order.sql")
@DisplayName("档案实拍的版本、审核与顺序")
class ListingRealShotOrderPersistenceTests extends AdminWriteHttp {
    private static final UUID PHOTO = UUID.fromString("00000000-0000-0000-0000-000000000031");
    private static final UUID VIDEO = UUID.fromString("00000000-0000-0000-0000-000000000032");
    private static final String SHOTS = ADMIN + "listings/00000000-0000-0000-0000-000000000020/real-shots";
    @TempDir
    static Path storage;

    @DynamicPropertySource
    static void privateRoot(DynamicPropertyRegistry properties) {
        properties.add("app.catalog.member-media-root", () -> storage.toString());
    }

    @Test
    @DisplayName("重排已发布档案的两项实拍后返回档案新版本，审计留存完整顺序")
    void reordersVerifiedShots() throws Exception {
        ObjectNode request = order("cd", 7, PHOTO, VIDEO);

        write(patch(SHOTS + "/order"), request).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(8)).andExpect(jsonPath("$.complianceStatus").value("VERIFIED"))
                .andExpect(jsonPath("$.publishStatus").value("PUBLISHED"));

        assertThat(jdbc.sql("SELECT sort_order FROM listing_media ORDER BY id").query(Integer.class).list())
                .containsExactly(0, 1, 90);
        JsonNode audit = json.readTree(jdbc.sql("""
                SELECT detail_json::text FROM admin_audit_log WHERE action=:action AND city_code='cd'
                """)
                .param("action", CatalogAudit.LISTING_REAL_SHOTS_REORDERED.code()).query(String.class).single());
        assertThat(audit.required("reorderedCount").asInt()).isEqualTo(2);
        assertThat(audit.required("orderedMediaIds").valueStream().map(JsonNode::asString))
                .containsExactly(PHOTO.toString(), VIDEO.toString());
    }

    @ParameterizedTest
    @CsvSource({"cq,7,404", "cd,6,409"})
    @DisplayName("档案跨城或版本过期时拒绝整批，素材顺序与审计保持原状")
    void rejectsWrongListingOrVersion(String city, long version, int statusCode) throws Exception {
        write(patch(SHOTS + "/order"), order(city, version, PHOTO, VIDEO)).andExpect(status().is(statusCode));

        assertThat(jdbc.sql("SELECT sort_order FROM listing_media ORDER BY id").query(Integer.class).list())
                .containsExactly(8, 3, 90);
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log").query(Long.class).single()).isZero();
    }

    @Test
    @DisplayName("重复实拍返回 400")
    void rejectsRepeatedShot() throws Exception {
        write(patch(SHOTS + "/order"), order("cd", 7, PHOTO, PHOTO)).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource({"true,9", "false,0"})
    @DisplayName("上传省略排序时仅按已有会员实拍追加，只有公开封面时首项从零开始")
    void uploadsAtMemberTail(boolean hasMembers, int expectedOrder) throws Exception {
        if (!hasMembers)
            jdbc.sql("DELETE FROM listing_media WHERE access_level='MEMBER_ONLY'").update();
        Cookie token = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        try (InputStream image = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid.png"))) {
            var file = new MockMultipartFile("file", "实拍.png", "image/png", image);

            JsonNode saved = body(mvc.perform(multipart(SHOTS).file(file).param("mediaType", "IMAGE")
                    .param("expectedVersion", "7").cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue()))
                    .andExpect(status().isCreated()));

            assertThat(jdbc.sql("SELECT sort_order FROM listing_media WHERE id=?")
                    .param(UUID.fromString(saved.required("mediaId").asString())).query(Integer.class).single())
                    .isEqualTo(expectedOrder);
        }
    }

    private ObjectNode order(String city, long version, UUID... ids) {
        ObjectNode request = json.createObjectNode().put("cityCode", city).put("expectedVersion", version);
        request.set("orderedMediaIds", json.valueToTree(List.of(ids)));
        return request;
    }
}
