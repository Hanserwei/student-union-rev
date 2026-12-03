package com.studentunion.catalog.web;

import java.util.UUID;

import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.CatalogQueries;
import com.studentunion.catalog.application.detail.MemberMediaDescriptor;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaFile;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 私有媒体入口仅向当前已登录并通过档案可见性检查的请求交付文件。 */
@RestController
class MemberMediaFileController {
    private final CatalogQueries catalog;
    private final MemberMediaStorage storage;

    MemberMediaFileController(CatalogQueries catalog, MemberMediaStorage storage) {
        this.catalog = catalog;
        this.storage = storage;
    }

    @ApiResponse(responseCode = "200", description = "与资源类型匹配的完整文件字节", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "206", description = "有效 Range 请求的文件片段", useReturnTypeSchema = true)
    @GetMapping(value = "/api/v1/cities/{cityCode}/listings/{displayCode}/real-shots/{id}/{variant:original|thumbnail}",
            produces = {"image/jpeg", "image/png", "image/webp", "image/gif", "video/mp4", "video/webm"})
    ResponseEntity<Resource> file(@PathVariable String cityCode, @PathVariable String displayCode,
            @PathVariable UUID id, @PathVariable String variant) {
        CityCode city;
        try {
            city = new CityCode(cityCode);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(ErrorCode.INVALID_CITY_CODE, "实拍路径中的城市代码无效");
        }
        MemberMediaDescriptor item = catalog.requireMemberMedia(city, displayCode, id);
        boolean thumbnail = "thumbnail".equals(variant);
        if (thumbnail && !item.hasThumbnail()) {
            throw new ResourceNotFoundException("实拍缩略图不存在");
        }
        MemberMediaFile file = storage.read(id, thumbnail, item.mediaType());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(file.contentType())
                .body(file.resource());
    }
}
