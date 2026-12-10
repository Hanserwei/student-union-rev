package com.studentunion.media.processing;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.media.audit.EvidenceAuditLog;
import com.studentunion.media.domain.BinaryObjectStorage;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.ReviewCityAuthorizer;

/** 授权到城市及报告的审核员只能读取有效、就绪的预览，成功和拒绝均记录审计。 */
@Service
public class ReviewPreviewReader {
    private final JdbcClient jdbc;
    private final BinaryObjectStorage objects;
    private final EvidenceAuditLog audit;
    private final ReviewCityAuthorizer authorization;
    private final Clock clock;

    ReviewPreviewReader(JdbcClient jdbc, BinaryObjectStorage objects, EvidenceAuditLog audit,
            ReviewCityAuthorizer authorization, Clock clock) {
        this.jdbc = jdbc;
        this.objects = objects;
        this.audit = audit;
        this.authorization = authorization;
        this.clock = clock;
    }

    /** 读取私有 PNG；对象不属于该报告、过期或尚未处理时统一隐藏。 */
    @Transactional
    public byte[] read(UUID reportId, UUID assetId, CityCode city, CurrentUser actor) {
        try {
            authorization.requireReview(actor, city);
        } catch (ForbiddenException denied) {
            audit.denied("READ_CONTENT", assetId, reportId, actor, city, "缺少城市审核授权");
            throw new ForbiddenException("无权读取该凭证");
        }
        // 与到期销毁互斥，防止已选中对象的审核请求拿到半份文件。
        Optional<String> key = jdbc.sql("""
                SELECT object_key FROM media_asset WHERE id = ? AND bound_owner_type = 'REPORT' AND bound_owner_id = ?
                  AND city_code = ? AND access_level = 'PRIVATE_REVIEW_EVIDENCE' AND processing_status = 'READY'
                  AND purged_at IS NULL AND retention_expires_at > ? FOR SHARE
                """).params(assetId, reportId, city.value(), Timestamp.from(clock.instant())).query(String.class)
                .optional();
        if (key.isEmpty()) {
            audit.denied("READ_CONTENT", assetId, reportId, actor, city, "材料不可读取");
            throw new ResourceNotFoundException("审核材料不可读取");
        }
        byte[] result = objects.read(BinaryObjectStorage.previewKey(key.get()),
                PrivatePreviewEncoder.MAX_PREVIEW_BYTES);
        audit.granted("READ_CONTENT", assetId, reportId, actor, city);
        return result;
    }
}
