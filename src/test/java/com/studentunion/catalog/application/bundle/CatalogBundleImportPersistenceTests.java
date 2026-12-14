package com.studentunion.catalog.application.bundle;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.PayloadApplicationEvent;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.studentunion.catalog.ListingPendingReviewEvent;
import com.studentunion.shared.transfer.job.TransferJobView;

import static com.studentunion.catalog.application.bundle.BundleSamples.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@DisplayName("真实 ZIP 目录、关联资料与车库草稿事务")
class CatalogBundleImportPersistenceTests extends BundleHttpFixture {
    private static final String FIRST = """
            {"sourceRef":"a","displayCode":"A","stageName":"甲","districtName":"成华区","age":0,
             "tagCodes":["t1"],"tagNames":[{"groupCode":"g1","name":"示例"}],"aliasCodes":["OLD"],
             "offers":[{"label":"甲","priceAmount":300},{"label":"乙","priceAmount":150}],
             "contacts":[{"channel":"QQ","displayLabel":"示例","externalUrl":"https://example.org"},
                         {"channel":"WECHAT","displayLabel":"示例二","externalUrl":null}],
             "media":%s}
            """.formatted(GALLERY);
    @Autowired
    ConfigurableApplicationContext context;

    @Test
    @DisplayName("ZIP 建立全套关联并静默入库，管理员、零版本及未核验初态准确")
    void createsLinkedDrafts() throws Exception {
        var reviews = new AtomicInteger();
        ApplicationListener<ApplicationEvent> listener = event -> {
            if (event instanceof PayloadApplicationEvent<?> payload
                    && payload.getPayload() instanceof ListingPendingReviewEvent)
                reviews.incrementAndGet();
        };
        byte[] bundle = archive(manifest(FIRST + ",{\"displayCode\":\"B\",\"stageName\":\"乙\"}"));

        TransferJobView job;
        context.addApplicationListener(listener);
        try {
            job = run("input.zip", bundle, Map.of());
        } finally {
            context.removeApplicationListener(listener);
        }

        assertThat(job.failedRows()).isZero();
        assertThat(job.totalRows()).isEqualTo(2);
        assertThat(count("""
                SELECT count(*) FROM listing l JOIN district d ON d.id = l.district_id
                WHERE l.city_code = 'cd' AND d.code = 'd1' AND l.version = 0 AND publish_status = 'DRAFT'
                  AND compliance_status = 'PENDING' AND published_at IS NULL
                  AND compliance_verified_at IS NULL AND compliance_verified_by IS NULL
                  AND l.created_by = '%s' AND l.modified_by = '%s'
                """.formatted(ACTOR, ACTOR))).isEqualTo(2);
        assertThat(count("""
                SELECT count(*) FROM listing l JOIN listing_tag lt ON lt.listing_id=l.id
                JOIN tag t ON t.id=lt.tag_id JOIN tag_group g ON g.id=t.group_id
                JOIN listing_code_alias a ON a.listing_id=l.id
                WHERE l.display_code='A' AND age=0 AND min_price_amount=150
                  AND t.code='t1' AND g.code='g1' AND a.alias_code='OLD'
                """)).isOne();
        assertThat(count("SELECT count(*) FROM listing_offer WHERE currency='CNY' AND service_count=1")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM listing_contact WHERE available = (sort_order = 0)")).isEqualTo(2);
        assertThat(count("""
                SELECT count(*) FROM listing_media WHERE access_level='PUBLIC'
                    AND media_type='IMAGE' AND url LIKE '/api/v1/public/media/listing-public/%.jpg'
                """)).isOne();
        assertThat(count("""
                SELECT count(*) FROM listing_media WHERE access_level='MEMBER_ONLY'
                    AND media_type='VIDEO' AND url IS NULL AND thumbnail_url IS NULL
                """)).isOne();
        assertThat(reviews.get()).isZero();
        assertThat(jdbc.sql("SELECT action FROM admin_audit_log").query(String.class).list())
                .containsExactlyInAnyOrder("DATA_IMPORT_SUBMITTED", "DATA_IMPORT_COMPLETED");
    }

    @Test
    @DisplayName("预检模拟新字典和批内占号，拒绝缺件、未知标签和状态注入，回执下载后业务库及文件仍为空")
    void dryRunAndWorkbook() throws Exception {
        long publicFiles = files("public");
        long privateFiles = files("members");
        byte[] bundle = archive(manifest(FIRST + """
                ,{"sourceRef":"b","displayCode":"OLD","stageName":"别名重复"},
                {"sourceRef":"c","displayCode":"C","stageName":"缺件","media":[{"bundlePath":"assets/missing.img"}]},
                {"sourceRef":"d","displayCode":"D","stageName":"缺标签","tagCodes":["x","y"]},
                {"sourceRef":"e","displayCode":"E","stageName":"非法","complianceStatus":"VERIFIED"}
                """));

        TransferJobView result = run("input.zip", bundle, Map.of("dryRun", "true"));

        assertThat(result.totalRows()).isEqualTo(5);
        assertThat(result.failedRows()).isEqualTo(4);
        List<Map<Integer, String>> errors = errors(result);
        assertThat(errors).hasSize(5);
        assertThat(errors.get(1)).containsEntry(1, "2").containsEntry(2, "b");
        assertThat(errors.get(1).get(4)).contains("重复");
        assertThat(errors.get(2).get(4)).contains("missing.img");
        assertThat(errors.get(3).get(4)).contains("x", "y");
        assertThat(errors.get(4).get(4)).contains("核验");
        assertThat(count("SELECT count(*) FROM listing")).isZero();
        assertThat(count("SELECT count(*) FROM district")).isZero();
        assertThat(count("SELECT count(*) FROM tag_group")).isZero();
        assertThat(files("members")).isEqualTo(privateFiles);
        assertThat(files("public")).isEqualTo(publicFiles);
    }

    @Test
    @DisplayName("单个失败行同时报告行政区、标签、年龄、报价和缺件问题，拒绝计数只加一")
    void combinesRowIssues() throws Exception {
        String rows = """
                {"displayCode":"BAD","stageName":"甲","districtCode":"missing","tagCodes":["unknown"],"age":-1,
                 "offers":[{"label":"甲","priceAmount":0}],"media":[{"bundlePath":"assets/missing.img"}]}
                """;

        TransferJobView result = run("bad.zip", archive(manifest(rows)), Map.of("dryRun", "true"));

        assertThat(result.failedRows()).isOne();
        assertThat(errors(result).get(1).get(4)).contains("行政区", "unknown", "年龄", "金额", "missing.img");
    }

    @Test
    @DisplayName("重放已发布编号和历史别名均跳过，不覆盖字典或写入新文件")
    void skipsExisting() throws Exception {
        run("a.zip", archive(manifest(FIRST)), Map.of());
        jdbc.sql("""
                UPDATE listing SET publish_status='PUBLISHED', compliance_status='VERIFIED', published_at=now(),
                    compliance_verified_at=now(),compliance_verified_by='reviewer',version=2
                """).update();
        jdbc.sql("UPDATE district SET name='旧名',sort_order=1").update();
        long originals = files("public");
        String duplicate = manifest(FIRST + ",{\"displayCode\":\"OLD\",\"stageName\":\"冲突\"}");

        TransferJobView replay = run("b.zip", archive(duplicate), Map.of());

        assertThat(replay.failedRows()).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM listing WHERE publish_status='PUBLISHED' AND version=2")).isOne();
        assertThat(count("SELECT count(*) FROM district WHERE name='旧名' AND sort_order=1")).isOne();
        assertThat(count("SELECT count(*) FROM tag_group")).isOne();
        assertThat(count("SELECT count(*) FROM tag")).isOne();
        assertThat(files("public")).isEqualTo(originals);
    }

    @Test
    @DisplayName("只有字典的轻量清单可幂等同步，后续千行 JSON 共用既有字典")
    void thousandRows() throws Exception {
        byte[] seed = manifest("").getBytes(UTF_8);
        run("manifest.json", seed, Map.of());
        run("manifest.json", seed, Map.of());
        String rows = IntStream.range(0, 1001)
                .mapToObj(i -> "{\"displayCode\":\"R" + i + "\",\"stageName\":\"测试\",\"tagCodes\":[\"t1\"]}")
                .collect(Collectors.joining(","));

        TransferJobView result = run("manifest.json", manifest(rows).getBytes(UTF_8),
                Map.of("autoCreateDictionaries", "false"));

        assertThat(result.totalRows()).isEqualTo(1001);
        assertThat(result.failedRows()).isZero();
        assertThat(count("SELECT count(*) FROM listing_tag")).isEqualTo(1001);
        assertThat(count("SELECT count(*) FROM admin_audit_log")).isEqualTo(6);
    }
}
