package com.studentunion.catalog.application.bundle.media;

import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.catalog.infrastructure.gallery.BundleMediaFile;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.error.ServiceUnavailableException;

/** 暂存和正式实拍使用同一私有目录。未认领的 UUID 没有档案关联，读取接口无法命中。 */
@Service
public class MemberMediaStagingService {
    private final JdbcClient jdbc;
    private final MemberMediaStorage storage;
    private final Clock clock;
    private final Duration retention;

    MemberMediaStagingService(JdbcClient jdbc, MemberMediaStorage storage, Clock clock,
            @Value("${app.catalog.staging-retention:7d}") Duration retention) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.clock = clock;
        if (!retention.isPositive())
            throw new IllegalArgumentException("实拍暂存期限必须为正");
        this.retention = retention;
    }

    /** 从可重开的请求临时文件核验原件并登记清理期限，不写单张运营审计或待审通知。
     * @throws ForbiddenException 当前操作者不是管理员
     * @throws ServiceUnavailableException 暂存文件不可读
     */
    @Transactional
    public StagedMemberMedia stage(Resource file, CurrentUser actor) {
        if (!actor.hasRole(ActorRole.ADMIN))
            throw new ForbiddenException("仅管理员可暂存导入实拍");
        UUID owner = UUID.fromString(Objects.requireNonNull(actor.principalId()));
        UUID id = UUID.randomUUID();
        try (InputStream input = file.getInputStream()) {
            BundleMediaFile media = BundleMediaFile.inspect(input);
            MessageDigest digest = digest();
            try (var content = new DigestInputStream(file.getInputStream(), digest)) {
                storage.writeTransactional(id, media.type().name(), content, null);
            }
            String hash = HexFormat.of().formatHex(digest.digest());
            Instant expires = clock.instant().plus(retention);
            jdbc.sql("""
                    INSERT INTO catalog_staged_member_media (id, created_by, media_type, sha256, expires_at)
                    VALUES (?, ?, ?, ?, ?)
                    """).params(id, owner, media.type().name(), hash, Timestamp.from(expires)).update();
            return new StagedMemberMedia(id, media.type(), hash, expires);
        } catch (IOException failure) {
            var error = new ServiceUnavailableException("上传文件暂时不可用");
            error.initCause(failure);
            throw error;
        }
    }

    /** 原件按行锁与销毁互斥，核实完整性后才消费标识。预检只读，回滚自动恢复暂存行。
     * @throws BusinessException 标识已过期、已认领、不属于提交人或原件已失效
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public MediaType resolve(UUID id, UUID owner, boolean dryRun) {
        String query = """
                SELECT media_type, sha256, expires_at FROM catalog_staged_member_media
                WHERE id = ? AND created_by = ? AND expires_at > ?
                """;
        StagedMemberMedia entry = jdbc.sql(query + (dryRun ? "" : " FOR UPDATE"))
                .params(id, owner, Timestamp.from(clock.instant()))
                .query((row, index) -> new StagedMemberMedia(id, MediaType.valueOf(row.getString(1)),
                        row.getString(2), row.getTimestamp(3).toInstant()))
                .optional().orElseThrow(() -> new BusinessException("暂存实拍不存在、已过期、已认领或不属于提交人"));
        verify(entry);
        if (!dryRun)
            jdbc.sql("DELETE FROM catalog_staged_member_media WHERE id = ?").param(id).update();
        return entry.mediaType();
    }

    /** 锁住到期记录再删除私有文件。清理失败保留登记，若事务中断则下轮按缺件幂等重试。 */
    @Scheduled(fixedDelayString = "${app.catalog.staging-cleanup-interval:5m}", initialDelayString = "${app.catalog.staging-cleanup-interval:5m}")
    @Transactional
    public void purgeExpired() {
        List<UUID> ids = jdbc.sql("""
                SELECT id FROM catalog_staged_member_media WHERE expires_at <= ?
                ORDER BY expires_at, id LIMIT 100 FOR UPDATE SKIP LOCKED
                """).param(Timestamp.from(clock.instant())).query(UUID.class).list();
        for (UUID id : ids) {
            if (storage.deleteQuietly(id)) {
                jdbc.sql("DELETE FROM catalog_staged_member_media WHERE id = ?").param(id).update();
            }
        }
    }

    private void verify(StagedMemberMedia entry) {
        MessageDigest digest = digest();
        String type = entry.mediaType().name();
        try (var input = new DigestInputStream(storage.read(entry.stagedMediaId(), false, type)
                .resource().getInputStream(), digest)) {
            BundleMediaFile file = BundleMediaFile.inspect(input);
            storage.checkSize(type, file.inspected().sizeBytes());
            if (entry.mediaType() != file.type() || !HexFormat.of().formatHex(digest.digest()).equals(entry.sha256())) {
                throw new BusinessException("暂存实拍内容校验失败，请重新上传");
            }
        } catch (IOException | ResourceNotFoundException missing) {
            throw new BusinessException("暂存实拍原件不可读，请重新上传");
        }
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException unsupported) {
            throw new IllegalStateException("缺少 SHA-256 摘要算法", unsupported);
        }
    }
}
