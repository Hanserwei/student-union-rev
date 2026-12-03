package com.studentunion.media.web;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.media.processing.ReviewPreviewReader;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.city.CityContextHolder;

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
    ResponseEntity<byte[]> content(@PathVariable UUID reportId, @PathVariable UUID assetId) {
        byte[] png = previews.read(reportId, assetId, CityContextHolder.requireCurrentCity(), actors.resolve());
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore()).body(png);
    }
}
