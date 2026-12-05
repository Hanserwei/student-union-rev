package com.studentunion.media.web.publicmedia;

import java.time.Duration;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.media.domain.LocalPublicObjectReader;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.media.MediaFileFormat;

/** 本地公开媒体的不可变字节响应。外部对象存储部署由适配器返回的公开地址自行交付。 */
@RestController
@ConditionalOnBean(LocalPublicObjectReader.class)
public final class LocalPublicMediaController {
    private final LocalPublicObjectReader objects;

    /** 接收仅能读取公开根的端口，私有凭证与会员实拍各自保留对象级授权。 */
    public LocalPublicMediaController(LocalPublicObjectReader objects) {
        this.objects = objects;
    }

    @Operation(operationId = "getLocalPublicMedia", summary = "读取本站公开媒体",
            description = "本地适配器按上传时签发的用途、年月和文件名交付图片或视频，支持 Range。")
    @GetMapping(value = PublicMediaUrl.LOCAL_ROUTE,
            produces = {"image/jpeg", "image/png", "image/webp", "image/gif", "video/mp4", "video/webm"})
    ResponseEntity<Resource> read(@PathVariable String usage, @PathVariable String year, @PathVariable String month,
            @PathVariable String fileName) {
        Resource file = objects.read(String.join("/", usage, year, month, fileName));
        String extension = fileName.substring(fileName.lastIndexOf('.') + 1);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(MediaFileFormat.fromExtension(extension).contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .header("X-Content-Type-Options", "nosniff").body(file);
    }
}
