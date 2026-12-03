package com.studentunion.media.web;

import java.io.IOException;
import java.io.InputStream;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.studentunion.media.application.MediaProperties;
import com.studentunion.media.application.ReviewEvidenceUpload;
import com.studentunion.media.application.ReviewEvidenceUploads;
import com.studentunion.shared.error.ContentTooLargeException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.city.CityContextHolder;

@RestController
class ReviewEvidenceController {

    private final ReviewEvidenceUploads uploads;
    private final CurrentUserResolver actors;

    private final MediaProperties limits;

    ReviewEvidenceController(ReviewEvidenceUploads uploads, CurrentUserResolver actors, MediaProperties limits) {
        this.limits = limits;
        this.uploads = uploads;
        this.actors = actors;
    }

    @PostMapping(value = "/api/v1/public/media/review-evidences", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ReviewEvidenceUpload upload(@RequestParam("file") MultipartFile file) throws IOException {
        // Servlet 同时接收较大的会员视频，公开凭证入口仍执行自己的单文件 HTTP 上限。
        if (file.getSize() > limits.maxFileSize().toBytes()) {
            throw new ContentTooLargeException("凭证图片超过上传容量限制");
        }
        try (InputStream input = file.getInputStream()) {
            return uploads.upload(input, file.getOriginalFilename(), file.getContentType(),
                    actors.resolve(), CityContextHolder.requireCurrentCity());
        }
    }
}
