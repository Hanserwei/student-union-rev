package com.studentunion.media.web.admin;

import io.swagger.v3.oas.annotations.Operation;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.studentunion.media.application.publicmedia.PublicMediaUploadResult;
import com.studentunion.media.application.publicmedia.PublicMediaUploadService;
import com.studentunion.shared.media.PublicMediaUsage;
import com.studentunion.shared.media.UploadMediaType;
import com.studentunion.shared.security.CurrentUserResolver;

@RestController
class PublicMediaUploadController {
    private static final String DESCRIPTION = "管理员可在创建档案前上传文件。IMAGE 接受 JPEG、PNG、WebP、GIF，默认最多 10MB；"
            + "VIDEO 接受 MP4、WebM，默认最多 50MB。可选 thumbnail 遵循图片限制。用途默认 LISTING_PUBLIC。"
            + "外部存储返回无凭据 HTTPS 地址，本地开发默认返回同源路径 "
            + "/api/v1/public/media/<用途>/<年>/<月>/<UUID>.<扩展名>。";

    private final PublicMediaUploadService uploads;
    private final CurrentUserResolver actors;

    PublicMediaUploadController(PublicMediaUploadService uploads, CurrentUserResolver actors) {
        this.uploads = uploads;
        this.actors = actors;
    }

    @Operation(operationId = "uploadPublicMedia", summary = "上传公开图片或视频", description = DESCRIPTION)
    @PostMapping(value = "/api/v1/admin/media/public", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    PublicMediaUploadResult upload(@RequestPart MultipartFile file,
            @RequestPart(required = false) @Nullable MultipartFile thumbnail, @RequestParam UploadMediaType mediaType,
            @RequestParam(defaultValue = "LISTING_PUBLIC") PublicMediaUsage usage) {
        return uploads.upload(file.getResource(), thumbnail == null ? null : thumbnail.getResource(), mediaType, usage,
                actors.resolve());
    }
}
