package com.studentunion.catalog.web.review;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.security.ReviewerCityFixture;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.AdminWriteHttp;
import com.studentunion.shared.web.trace.RequestIdFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(statements = "TRUNCATE city, tag_group, admin_audit_log CASCADE")
@Sql("/catalog/discovery.sql")
@Sql(statements = """
        INSERT INTO listing (city_code, display_code, district_id, stage_name, version)
        SELECT city_code, 'P2', id, '已修订草稿', 3 FROM district WHERE city_code = 'cd' AND code = 'jj';
        """)
@DisplayName("档案批量审核的逐项提交与审计")
class ListingReviewBatchPersistenceTests extends AdminWriteHttp {
    private static final UUID REVIEWER = UUID.randomUUID();
    private static final CityCode CD = new CityCode("cd");
    private static final CityCode CQ = new CityCode("cq");
    private static final String VERIFY = "/api/v1/review/listings/batch-verify";
    private static final String REVOKE = "/api/v1/review/listings/batch-revoke";

    @BeforeEach
    void grantReviewer() {
        ReviewerCityFixture.grant(jdbc, REVIEWER, CD);
    }

    @Test
    @DisplayName("审核员核验多个待审版本后草稿仍未发布，每份档案分别记录审核人和备注")
    void verifiesWithoutPublishing() throws Exception {
        VersionedTarget<UUID> first = listing(CD, "H-P");
        VersionedTarget<UUID> second = listing(CD, "P2");
        String note = "已核对本批资料及授权";
        ObjectNode request = verification(List.of(first, second)).put("note", note);

        String trace = write(asReviewer(VERIFY), request).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(2))
                .andExpect(jsonPath("$.succeededCount").value(2))
                .andExpect(jsonPath("$.failedCount").value(0))
                .andExpect(jsonPath("$.items[*].id").value(contains(first.id().toString(), second.id().toString())))
                .andExpect(jsonPath("$.items[*].status").value(contains("SUCCEEDED", "SUCCEEDED")))
                .andExpect(jsonPath("$.items[*].version").value(contains(1, 4)))
                .andReturn().getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);

        assertThat(jdbc.sql("""
                SELECT l.id FROM listing l JOIN admin_audit_log a ON a.target_id = l.id::text
                 WHERE l.publish_status = 'DRAFT' AND l.published_at IS NULL AND l.compliance_status = 'VERIFIED'
                   AND l.compliance_verified_at IS NOT NULL AND l.compliance_verified_by = a.actor_user_id::text
                   AND a.city_code = l.city_code AND a.detail_json->>'version' = l.version::text
                   AND a.trace_id = ? AND a.actor_user_id = ? AND a.action = ? AND a.reason = ?
                """).params(trace, REVIEWER, CatalogAudit.LISTING_COMPLIANCE_VERIFIED.code(), note)
                .query(UUID.class).list()).containsExactlyInAnyOrder(first.id(), second.id());
    }

    @Test
    @DisplayName("管理员遇到旧版本、已发布及异城档案时逐项返回原因，后续有效档案仍提交且空白备注存为空")
    void isolatesFailures() throws Exception {
        VersionedTarget<UUID> revised = listing(CD, "P2");
        var stale = new VersionedTarget<>(revised.id(), revised.expectedVersion() - 1);
        VersionedTarget<UUID> published = listing(CD, "A1");
        VersionedTarget<UUID> other = listing(CQ, "A1");
        VersionedTarget<UUID> valid = listing(CD, "H-P");
        ObjectNode request = verification(List.of(stale, published, other, valid)).put("note", "  \t ");

        write(post(VERIFY).header(CityContextResolver.CITY_HEADER, CD.value()), request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.succeededCount").value(1))
                .andExpect(jsonPath("$.failedCount").value(3))
                .andExpect(jsonPath("$.items[*].status").value(contains("FAILED", "FAILED", "FAILED", "SUCCEEDED")))
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[0].detail").value("资料版本已变更，请重新读取后再提交"))
                .andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].detail").value("本版档案未满足重新核验或通过审核的条件"))
                .andExpect(jsonPath("$.items[2].errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.items[2].detail").value("档案不存在"))
                .andExpect(jsonPath("$.items[3].id").value(valid.id().toString()))
                .andExpect(jsonPath("$.items[3].version").value(1));

        assertThat(listing(CD, "P2")).isEqualTo(revised);
        assertThat(listing(CD, "A1")).isEqualTo(published);
        assertThat(listing(CQ, "A1")).isEqualTo(other);
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE action = ? AND reason IS NULL")
                .param(CatalogAudit.LISTING_COMPLIANCE_VERIFIED.code()).query(String.class).list())
                .containsExactly(valid.id().toString());
    }

    @Test
    @DisplayName("批量撤销立即下架已发布档案，并为每份撤销决定保留相同理由")
    void revokesWithReason() throws Exception {
        VersionedTarget<UUID> first = listing(CD, "A1");
        VersionedTarget<UUID> second = listing(CD, "A10");
        String reason = "发布授权已撤回";
        ObjectNode request = json.createObjectNode().put("reason", reason);
        request.set("items", json.valueToTree(List.of(first, second)));

        write(asReviewer(REVOKE), request).andExpect(status().isOk())
                .andExpect(jsonPath("$.succeededCount").value(2))
                .andExpect(jsonPath("$.items[*].version").value(contains(1, 1)));

        assertThat(jdbc.sql("""
                SELECT l.id FROM listing l JOIN admin_audit_log a ON a.target_id = l.id::text
                 WHERE l.compliance_status = 'REVOKED' AND l.publish_status = 'UNPUBLISHED' AND l.version = 1
                   AND a.actor_user_id = ? AND a.action = ? AND a.reason = ?
                """).params(REVIEWER, CatalogAudit.LISTING_COMPLIANCE_REVOKED.code(), reason)
                .query(UUID.class).list()).containsExactlyInAnyOrder(first.id(), second.id());
    }

    private VersionedTarget<UUID> listing(CityCode city, String code) {
        return jdbc.sql("SELECT id, version FROM listing WHERE city_code = ? AND display_code = ?")
                .params(city.value(), code)
                .query((row, index) -> new VersionedTarget<>(row.getObject("id", UUID.class), row.getLong("version")))
                .single();
    }

    private ObjectNode verification(List<VersionedTarget<UUID>> items) {
        ObjectNode body = json.createObjectNode().put("contentLawful", true).put("publicationAuthorized", true);
        body.set("items", json.valueToTree(items));
        return body;
    }

    private static MockHttpServletRequestBuilder asReviewer(String path) {
        return post(path).header(CityContextResolver.CITY_HEADER, CD.value())
                .with(user(REVIEWER.toString()).roles(ActorRole.REVIEWER.roleName()));
    }
}
