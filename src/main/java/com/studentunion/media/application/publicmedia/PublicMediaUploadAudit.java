package com.studentunion.media.application.publicmedia;

import java.util.HashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.media.application.MediaAudit;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PublicMediaUsage;

/** 对象存储与 JDBC 不能共同提交。上传用例在本短事务提交后才向客户端交付地址。 */
@Service
public class PublicMediaUploadAudit {
    private final AdminAuditRecorder audit;

    PublicMediaUploadAudit(AdminAuditRecorder audit) {
        this.audit = audit;
    }

    /** 记录服务端生成的对象键及实测大小，可由请求 traceId 核对一次上传中的原件和缩略图。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(CurrentUser actor, PublicMediaUsage usage, PublicMediaUploadResult upload,
            @Nullable Long thumbnailSizeBytes) {
        Map<String, Object> detail = new HashMap<>();
        detail.put("usage", usage);
        detail.put("mediaType", upload.mediaType());
        detail.put("objectKey", upload.objectKey());
        detail.put("sizeBytes", upload.sizeBytes());
        if (upload.thumbnailObjectKey() != null && thumbnailSizeBytes != null) {
            detail.put("thumbnailObjectKey", upload.thumbnailObjectKey());
            detail.put("thumbnailSizeBytes", thumbnailSizeBytes);
        }
        audit.record(actor, MediaAudit.PUBLIC_MEDIA_UPLOADED, upload.objectKey(), null, null, detail);
    }
}
