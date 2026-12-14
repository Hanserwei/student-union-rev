package com.studentunion.catalog.application.bundle;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.catalog.application.bundle.media.BundleMediaService;
import com.studentunion.catalog.infrastructure.bundle.BundleSource;
import com.studentunion.shared.transfer.job.TransferJobView;

import static com.studentunion.catalog.application.bundle.BundleSamples.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

@DisplayName("独立档案事务之间的地区变更与资料包展开预算")
class CatalogBundleRowPersistenceTests extends BundleHttpFixture {
    @MockitoSpyBean
    BundleMediaService media;
    @Autowired
    PlatformTransactionManager manager;

    @Test
    @DisplayName("媒体写入期间同城仍可占号，保存前复核发现别名冲突并补偿两类新文件")
    void rechecksAfterMedia() throws Exception {
        long covers = files("public");
        long members = files("members");
        var other = new TransactionTemplate(manager);
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        doAnswer(invocation -> {
            Object result = invocation.callRealMethod();
            other.executeWithoutResult(_ -> {
                boolean locked = jdbc.sql("SELECT pg_try_advisory_xact_lock(19547, hashtext('cd'))")
                        .query(Boolean.class).single();
                assertThat(locked).isTrue();
                jdbc.sql("""
                        INSERT INTO listing (city_code, display_code, district_id, stage_name)
                        SELECT city_code, 'RACE', id, '先提交者' FROM district WHERE city_code = 'cd'
                        """).update();
            });
            return result;
        }).when(media).resolve(any(), any(), any(), any(), any());
        byte[] input = archive(manifest("""
                {"displayCode":"LATE","aliasCodes":["RACE"],"stageName":"并发导入","media":%s}
                """.formatted(GALLERY)));

        TransferJobView job = run("race.zip", input, Map.of());

        assertThat(job.failedRows()).isOne();
        assertThat(errors(job).toString()).contains("RACE", "历史别名");
        assertThat(jdbc.sql("SELECT display_code FROM listing").query(String.class).list()).containsExactly("RACE");
        assertThat(files("public")).isEqualTo(covers);
        assertThat(files("members")).isEqualTo(members);
    }

    @ParameterizedTest
    @ValueSource(strings = {"city", "district"})
    @DisplayName("上一行提交后停用站点或行政区，下一行拒绝并补偿新写入的两类文件")
    void checksLatestDirectory(String table) throws Exception {
        long covers = files("public");
        long members = files("members");
        var other = new TransactionTemplate(manager);
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        var row = new AtomicInteger();
        doAnswer(invocation -> {
            if (row.incrementAndGet() == 2) {
                other.executeWithoutResult(_ -> jdbc.sql("UPDATE " + table + " SET enabled = false").update());
            }
            return invocation.callRealMethod();
        }).when(media).resolve(any(), any(), any(), any(), any());
        byte[] input = archive(manifest("""
                {"displayCode":"KEPT","stageName":"已保存"},
                {"displayCode":"LATE","stageName":"后续档案","media":%s}
                """.formatted(GALLERY)));

        TransferJobView job = run("region.zip", input, Map.of());

        assertThat(job.failedRows()).isOne();
        assertThat(jdbc.sql("SELECT display_code FROM listing").query(String.class).list()).containsExactly("KEPT");
        assertThat(errors(job).toString()).contains("LATE", "停用");
        assertThat(files("public")).isEqualTo(covers);
        assertThat(files("members")).isEqualTo(members);
    }

    @Test
    @DisplayName("基础错误仅检查引用，超额尝试不吃掉余量，最后一次重复展开恰好达上限")
    void sharesZipBudget() throws Exception {
        // 模拟已有大包仅剩两份视频的展开空间，不生成 GiB 级测试文件。
        doAnswer(invocation -> {
            BundleSource source = invocation.getArgument(1);
            if (Long.valueOf(0).equals(ReflectionTestUtils.getField(source, "materializedBytes"))) {
                ReflectionTestUtils.setField(source, "materializedBytes", (1L << 30) - 2L * MP4.length);
            }
            return invocation.callRealMethod();
        }).when(media).resolve(any(), any(), any(), any(), any());
        byte[] input = archive(manifest("""
                {"displayCode":"BAD","stageName":"","media":[{"bundlePath":"assets/clip.img"}]},
                {"displayCode":"FIRST","stageName":"甲","media":[{"bundlePath":"assets/clip.img"}]},
                {"displayCode":"LARGE","stageName":"乙","media":[{"bundlePath":"assets/cover.img"}]},
                {"displayCode":"LAST","stageName":"丙","media":[{"bundlePath":"assets/clip.img"}]},
                {"displayCode":"OVER","stageName":"丁","media":[{"bundlePath":"assets/clip.img"}]}
                """));

        TransferJobView preview = run("budget.zip", input, Map.of("dryRun", "true"));
        TransferJobView actual = run("budget.zip", input, Map.of());

        assertThat(preview.failedRows()).isEqualTo(3);
        assertThat(errors(preview)).isEqualTo(errors(actual));
        assertThat(jdbc.sql("SELECT display_code FROM listing").query(String.class).list())
                .containsExactlyInAnyOrder("FIRST", "LAST");
    }
}
