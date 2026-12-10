package com.studentunion.media.application;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.studentunion.media.audit.EvidenceAuditLog;
import com.studentunion.media.domain.BinaryObjectStorage;
import com.studentunion.media.domain.EvidenceClaim;
import com.studentunion.media.domain.EvidenceFile;
import com.studentunion.media.domain.ImageFileInspector;
import com.studentunion.media.domain.ImageMetadata;
import com.studentunion.media.domain.MediaAsset;
import com.studentunion.media.domain.MediaAssetRepository;
import com.studentunion.media.infrastructure.MediaProcessingQueue;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.OpaqueTokens;

/** 在有界输入校验后持久化私有资产、处理任务与上传审计。 */
@Service
public class ReviewEvidenceUploads {

    private static final DateTimeFormatter DIRECTORY = DateTimeFormatter.ofPattern("uuuu/MM").withZone(ZoneOffset.UTC);

    private final MediaProperties properties;
    private final BinaryObjectStorage objects;
    private final MediaAssetRepository assets;
    private final MediaProcessingQueue queue;
    private final EvidenceAuditLog audit;
    private final Clock clock;

    ReviewEvidenceUploads(MediaProperties properties, BinaryObjectStorage objects, MediaAssetRepository assets,
            MediaProcessingQueue queue, EvidenceAuditLog audit, Clock clock) {
        this.properties = properties;
        this.objects = objects;
        this.assets = assets;
        this.queue = queue;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * 上传单张图片并向持有人返回新令牌。调用方持有并关闭输入流。
     * @throws IOException 上传输入读取失败
     */
    @Transactional
    public ReviewEvidenceUpload upload(InputStream input, @Nullable String filename, @Nullable String mime,
            CurrentUser actor, CityCode city) throws IOException {
        byte[] bytes = ImageFileInspector.read(input, Math.toIntExact(properties.maxFileSize().toBytes()));
        ImageMetadata image = ImageFileInspector.inspect(bytes, filename, mime);
        Instant now = clock.instant();
        UUID id = UUID.randomUUID();
        String key = DIRECTORY.format(now) + "/" + UUID.randomUUID() + "." + image.extension();
        String token = OpaqueTokens.generate();
        UUID uploader = actor.principalId() == null ? null : UUID.fromString(actor.principalId());
        EvidenceFile file = new EvidenceFile(key, image, bytes.length, OpaqueTokens.sha256(bytes));
        EvidenceClaim claim = new EvidenceClaim(uploader, OpaqueTokens.hash(token), now.plus(properties.retention()),
                city);
        MediaAsset asset = MediaAsset.privateEvidence(id, file, claim);

        assets.save(asset);
        queue.enqueue(id, now);
        audit.granted("UPLOAD", id, null, actor, city);
        objects.put(key, bytes);
        // 文件系统不能参与 JDBC 事务。补偿在最外层事务结束后执行，避免嵌套调用留下无主文件。
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    objects.delete(key);
                }
            }
        });
        return new ReviewEvidenceUpload(id, token, image.contentType(), bytes.length, "PENDING");
    }
}
