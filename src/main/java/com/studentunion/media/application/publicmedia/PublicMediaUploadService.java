package com.studentunion.media.application.publicmedia;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.PublicObjectUpload;
import com.studentunion.media.StoredPublicObject;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.domain.PublicMediaUsage;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ContentTooLargeException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ServiceUnavailableException;
import com.studentunion.shared.media.InspectedMediaFile;
import com.studentunion.shared.media.MediaUploadInspector;
import com.studentunion.shared.media.PublicMediaWriter;
import com.studentunion.shared.media.UploadMediaType;
import com.studentunion.shared.web.trace.RequestIdFilter;

/** 管理员可先上传公开对象再提交业务表单，审计或任一文件失败均补偿已写入的对象。 */
@Service
public class PublicMediaUploadService implements PublicMediaWriter {
    private static final Logger log = LoggerFactory.getLogger(PublicMediaUploadService.class);

    private final PublicStorageProperties properties;
    private final PublicObjectStorage storage;
    private final PublicMediaUploadAudit audit;
    private final Clock clock;

    PublicMediaUploadService(PublicStorageProperties properties, PublicObjectStorage storage,
            PublicMediaUploadAudit audit,
            Clock clock) {
        this.properties = properties;
        this.storage = storage;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * 从可重复打开的请求暂存资源上传主文件和可选缩略图，返回可直接回填的公开地址。
     * @throws ForbiddenException 主体缺少管理权限
     * @throws BusinessException 真实签名不符合声明类型
     * @throws ContentTooLargeException 文件超过该类型上限
     * @throws ConflictException 存储中已存在本次请求分配的键
     * @throws ServiceUnavailableException 暂存文件或对象存储不可用，或适配器未返回可匿名长期读取的公开地址
     */
    public PublicMediaUploadResult upload(Resource file, @Nullable Resource thumbnail, UploadMediaType mediaType,
            PublicMediaUsage usage, CurrentUser actor) {
        if (!actor.hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("仅管理员可上传公开媒体");
        }
        Instant now = clock.instant();
        List<String> createdKeys = new ArrayList<>(2);
        try {
            PublishedFile main = store(file, mediaType, usage, now, createdKeys);
            PublishedFile preview = thumbnail == null
                    ? null
                    : store(thumbnail, UploadMediaType.IMAGE, usage, now, createdKeys);
            var result = new PublicMediaUploadResult(mediaType, main.object().url(),
                    preview == null ? null : preview.object().url(), main.object().objectKey(),
                    preview == null ? null : preview.object().objectKey(), main.metadata().format().contentType(),
                    main.metadata().sizeBytes(), now);
            audit.record(actor, usage, result, preview == null ? null : preview.metadata().sizeBytes());
            return result;
        } catch (RuntimeException failure) {
            compensate(createdKeys);
            throw failure;
        }
    }

    /** 任务预检也须尊重部署方收紧的公开文件限额。 */
    @Override
    public void checkSize(InspectedMediaFile file) {
        long limit = file.format().contentType().startsWith("image/")
                ? properties.imageMaxSize().toBytes()
                : properties.videoMaxSize().toBytes();
        if (file.sizeBytes() > limit)
            throw new ContentTooLargeException("公开媒体超过配置上限");
    }

    /** 资料包共享上传端点的键生成和回执校验。任务级审计由传输中心统一负责。 */
    @Override
    public String put(PublicMediaUsage usage, InspectedMediaFile file, InputStream content) {
        checkSize(file);
        var keys = new ArrayList<String>(1);
        // 先挂接补偿，再请求存储。即使存储成功后回执校验失败，也能按本次请求键清理。
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK)
                    compensate(keys);
            }
        });
        String key = PublicMediaObjectKeys.generate(usage, clock.instant(), file.format());
        return publish(new PublicObjectUpload(key, file.format().contentType(), file.sizeBytes(), content), keys).url();
    }

    /** 第一遍在固定内存内实测大小与签名，第二遍重开同一个 Servlet 暂存文件，向厂商传递确定的长度。 */
    private PublishedFile store(Resource file, UploadMediaType type, PublicMediaUsage usage, Instant now,
            List<String> createdKeys) {
        long limit = (type == UploadMediaType.IMAGE ? properties.imageMaxSize() : properties.videoMaxSize()).toBytes();
        try {
            if (file.contentLength() > limit) {
                throw new ContentTooLargeException("媒体文件超过允许的体积");
            }
            InspectedMediaFile metadata;
            try (InputStream probe = file.getInputStream()) {
                metadata = MediaUploadInspector.copyTo(probe, OutputStream.nullOutputStream(), type, limit);
            }

            String key = PublicMediaObjectKeys.generate(usage, now, metadata.format());
            try (InputStream content = file.getInputStream()) {
                var command = new PublicObjectUpload(key, metadata.format().contentType(), metadata.sizeBytes(),
                        content);
                return new PublishedFile(publish(command, createdKeys), metadata);
            }
        } catch (IOException failure) {
            var unavailable = new ServiceUnavailableException("上传暂存文件暂时不可用");
            unavailable.initCause(failure);
            throw unavailable;
        }
    }

    /** 只有 put 正常返回才拥有请求键。登记后再核对回执，地址错误时仍能补偿而无需信任厂商返回的键。 */
    private StoredPublicObject publish(PublicObjectUpload command, List<String> createdKeys) {
        StoredPublicObject receipt;
        try {
            receipt = storage.put(command);
        } catch (ConflictException | ServiceUnavailableException controlled) {
            throw controlled;
        } catch (RuntimeException failure) {
            var unavailable = new ServiceUnavailableException("公开媒体存储暂时不可用");
            unavailable.initCause(failure);
            throw unavailable;
        }
        String key = command.objectKey();
        createdKeys.add(key);
        if (receipt == null || !key.equals(receipt.objectKey())) {
            throw new ServiceUnavailableException("公开存储回执与上传对象不符");
        }
        if (!isPermanentUrl(receipt.url(), key)) {
            throw new ServiceUnavailableException("公开存储未返回可用的永久地址");
        }
        return receipt;
    }

    /** 只有无基址的本地部署交付本站相对路径。适配器不得向业务回执传入短时签名查询。 */
    private boolean isPermanentUrl(@Nullable String url, String key) {
        if (url == null) {
            return false;
        }
        if (url.startsWith("/")) {
            return properties.publicBaseUrl() == null && "local".equals(properties.provider())
                    && url.equals(PublicMediaUrl.LOCAL_PATH_PREFIX + key);
        }
        try {
            URI uri = URI.create(new ExternalUrl(url).value());
            return uri.getRawQuery() == null && uri.getRawFragment() == null;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /** 保留原始失败，同时尽力清理每个成功键。清理故障可由 traceId 及公开对象键追查。 */
    private void compensate(List<String> keys) {
        for (String key : keys.reversed()) {
            try {
                storage.delete(key);
            } catch (RuntimeException deletionFailure) {
                log.error("请求 {} 的公开对象 {} 补偿删除失败", RequestIdFilter.currentOrNew(), key, deletionFailure);
            }
        }
    }

    /**
     * @param object 已发布并经校验的对象回执
     * @param metadata 实测签名和字节数
     */
    private record PublishedFile(StoredPublicObject object, InspectedMediaFile metadata) {}
}
