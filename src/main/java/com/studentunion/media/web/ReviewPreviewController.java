package com.studentunion.media.web;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.media.processing.ReviewPreviewReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.city.CityContextHolder;
import com.studentunion.shared.web.city.CityContextResolver;

@RestController
class ReviewPreviewController {
    private final ReviewPreviewReader previews;
    private final CurrentUserResolver actors;

    ReviewPreviewController(ReviewPreviewReader previews, CurrentUserResolver actors) {
        this.previews = previews;
        this.actors = actors;
    }

    @ApiResponse(responseCode = "200", description = "经授权的 PNG 预览字节", content =
            @Content(mediaType = MediaType.IMAGE_PNG_VALUE, schema = @Schema(type = "string", format = "binary")))
    @GetMapping(value = "/api/v1/review/reports/{reportId}/evidences/{assetId}/content", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<Resource> content(@PathVariable UUID reportId, @PathVariable UUID assetId) {
        return preview(CityContextHolder.requireCurrentCity(), reportId, assetId);
    }

    @Operation(operationId = "getReviewEvidenceContentByCity", summary = "按路径城市读取审核凭证预览",
            description = "浏览器可直接加载经授权的 PNG 预览，城市范围由路径指定。")
    @GetMapping(value = "/api/v1/review/cities/{cityCode}/reports/{reportId}/evidences/{assetId}/content",
            produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<Resource> contentByCity(@PathVariable String cityCode, @PathVariable UUID reportId,
            @PathVariable UUID assetId) {
        return preview(CityContextResolver.fromPath(cityCode), reportId, assetId);
    }

    private ResponseEntity<Resource> preview(CityCode city, UUID reportId, UUID assetId) {
        // 事务内读出的限长脱敏 PNG 快照可在资产销毁后完成本次响应；Resource 由 MVC 处理 Range。
        byte[] png = previews.read(reportId, assetId, city, actors.resolve());
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore())
                .body(new ByteArrayResource(png));
    }
}
