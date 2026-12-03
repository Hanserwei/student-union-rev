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

import com.studentunion.media.application.ReviewEvidenceUpload;
import com.studentunion.media.application.ReviewEvidenceUploads;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.city.CityContextHolder;

@RestController
class ReviewEvidenceController {

    private final ReviewEvidenceUploads uploads;
    private final CurrentUserResolver actors;

    ReviewEvidenceController(ReviewEvidenceUploads uploads, CurrentUserResolver actors) {
        this.uploads = uploads;
        this.actors = actors;
    }

    @PostMapping(value = "/api/v1/public/media/review-evidences", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ReviewEvidenceUpload upload(@RequestParam("file") MultipartFile file) throws IOException {
        try (InputStream input = file.getInputStream()) {
            return uploads.upload(input, file.getOriginalFilename(), file.getContentType(),
                    actors.resolve(), CityContextHolder.requireCurrentCity());
        }
    }
}
