package com.studentunion.catalog.application.bundle.media;

import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.catalog.domain.profile.StagedMediaClaim;
import com.studentunion.catalog.domain.profile.StagedMemberMedia;
import com.studentunion.catalog.infrastructure.bundle.StagedMemberMediaRepository;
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
    private static final String CLEANUP_INTERVAL = "${app.catalog.staging-cleanup-interval:5m}";
    private final StagedMemberMediaRepository repository;
    private final MemberMediaStorage storage;
    private final Clock clock;
    private final Duration retention;

    MemberMediaStagingService(StagedMemberMediaRepository repository, MemberMediaStorage storage, Clock clock,
            @Value("${app.catalog.staging-retention:7d}") Duration retention) {
        this.repository = repository;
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
            var entry = new StagedMemberMedia(id, media.type(), hash, expires);
            repository.register(owner, entry);
            return entry;
        } catch (IOException failure) {
            var error = new ServiceUnavailableException("上传文件暂时不可用");
            error.initCause(failure);
            throw error;
        }
    }

    /**
     * 只核对当前归属、时效及原件摘要，不加行锁或消耗认领资格。
     * @throws BusinessException 暂存不属于提交人、已失效或摘要不一致
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public MediaType preview(StagedMediaClaim claim) {
        StagedMemberMedia entry = repository.requireAvailable(claim, clock.instant());
        verify(entry);
        return entry.mediaType();
    }

    /**
     * 持行锁与销毁互斥，核实完整性后才消费标识，档案回滚时自动恢复暂存行。
     * @throws BusinessException 暂存不属于提交人、已失效或摘要不一致
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public MediaType claim(StagedMediaClaim claim) {
        StagedMemberMedia entry = repository.lockAvailable(claim, clock.instant());
        verify(entry);
        repository.claim(claim, clock.instant());
        return entry.mediaType();
    }

    /** 失败件单独退避，未处理的过期件不必等待其恢复。事务中断时下轮按缺件幂等重试。 */
    @Scheduled(fixedDelayString = CLEANUP_INTERVAL, initialDelayString = CLEANUP_INTERVAL)
    @Transactional
    public void purgeExpired() {
        Instant now = clock.instant();
        for (UUID id : repository.lockExpired(now)) {
            if (storage.deleteQuietly(id)) {
                repository.removeExpired(id, now);
            } else {
                repository.postpone(id, now);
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
