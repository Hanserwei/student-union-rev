package com.studentunion.catalog.application.bundle;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.catalog.application.bundle.media.MemberMediaStagingService;
import com.studentunion.catalog.domain.profile.StagedMediaClaim;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.error.BusinessException;

import static com.studentunion.catalog.application.bundle.BundleSamples.JPEG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;

@DisplayName("暂存实拍的清理进度与认领互斥")
class MemberMediaCleanupPersistenceTests extends BundleHttpFixture {
    @Autowired
    MemberMediaStagingService staging;
    @Autowired
    TransactionTemplate transactions;
    @MockitoSpyBean
    MemberMediaStorage storage;
    @MockitoSpyBean
    Clock clock;

    @Test
    @DisplayName("最早一百件连续删除失败时下一轮仍清除第一百零一件，退避不延长认领期")
    void backsOffFailures() throws Exception {
        jdbc.sql("""
                INSERT INTO catalog_staged_member_media (id, created_by, media_type, sha256, expires_at)
                SELECT gen_random_uuid(), ?, 'IMAGE', repeat('a', 64), now() - interval '1 hour'
                FROM generate_series(1, 100)
                """).param(UUID.fromString(ACTOR)).update();
        UUID last = staged();
        expire(last);
        Path original = volume.resolve("members").resolve(last.toString()).resolve("original.jpg");
        doAnswer(call -> last.equals(call.getArgument(0)) && (boolean) call.callRealMethod())
                .when(storage).deleteQuietly(any());

        staging.purgeExpired();
        assertThat(original).exists();
        assertThat(count("""
                SELECT count(*) FROM catalog_staged_member_media
                WHERE cleanup_failures = 1 AND next_cleanup_at > now() AND expires_at <= now()
                """)).isEqualTo(100);
        staging.purgeExpired();

        assertThat(original).doesNotExist();
        UUID failed = jdbc.sql("SELECT id FROM catalog_staged_member_media LIMIT 1").query(UUID.class).single();
        assertThatThrownBy(
                () -> transactions.executeWithoutResult(
                        _ -> staging.resolve(new StagedMediaClaim(failed, UUID.fromString(ACTOR)), false)))
                .isInstanceOf(BusinessException.class);
        jdbc.sql("UPDATE catalog_staged_member_media SET next_cleanup_at = now()").update();
        staging.purgeExpired();
        assertThat(count("SELECT count(*) FROM catalog_staged_member_media WHERE cleanup_failures = 2")).isEqualTo(100);
    }

    @Test
    @DisplayName("正式认领尚未提交时清理线程跳过持锁行，回滚后原文件和登记可以重新使用")
    void skipsClaimInProgress() throws Exception {
        UUID id = staged();
        var claim = new StagedMediaClaim(id, UUID.fromString(ACTOR));
        Instant now = clock.instant();
        Path original = volume.resolve("members").resolve(id.toString()).resolve("original.jpg");
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            transactions.executeWithoutResult(status -> {
                staging.resolve(claim, false);
                // 另一连接已到清理时刻，能看到未提交删除之前的登记，必须跳过被认领事务锁住的行。
                doReturn(now.plus(8, ChronoUnit.DAYS)).when(clock).instant();
                try {
                    pool.submit(staging::purgeExpired).get(5, TimeUnit.SECONDS);
                } catch (Exception failure) {
                    throw new AssertionError(failure);
                }
                status.setRollbackOnly();
            });
        }
        doReturn(now).when(clock).instant();
        assertThat(original).hasBinaryContent(JPEG);
        transactions.executeWithoutResult(_ -> staging.resolve(claim, false));
        assertThat(count("SELECT count(*) FROM catalog_staged_member_media")).isZero();
    }

    private UUID staged() throws Exception {
        return UUID.fromString(stage(JPEG).required("stagedMediaId").asString());
    }

    private void expire(UUID id) {
        jdbc.sql("UPDATE catalog_staged_member_media SET expires_at = now() - interval '1 minute' WHERE id = ?")
                .param(id).update();
    }
}
