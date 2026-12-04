package com.studentunion.identity.web;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.studentunion.identity.ProfileAvatarUrl;
import com.studentunion.identity.application.avatar.AccountAvatars;
import com.studentunion.identity.application.avatar.AvatarImageEncoder;
import com.studentunion.shared.security.CurrentUserResolver;

@RestController
class AccountAvatarController {
    private final CurrentUserResolver currentUser;
    private final AccountAvatars avatars;

    AccountAvatarController(CurrentUserResolver currentUser, AccountAvatars avatars) {
        this.currentUser = currentUser;
        this.avatars = avatars;
    }

    @Operation(operationId = "uploadMyAvatar", summary = "上传本人的 JPEG 或 PNG 头像")
    @PutMapping(path = "/api/v1/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void upload(@RequestPart("file") MultipartFile file) throws IOException {
        UUID owner = UUID.fromString(Objects.requireNonNull(currentUser.resolve().principalId()));
        try (InputStream input = file.getInputStream()) {
            avatars.replace(owner, AvatarImageEncoder.encode(input, file.getContentType()));
        }
    }

    @Operation(operationId = "getPublicAvatar", summary = "读取会员当前的公开头像")
    @GetMapping(path = ProfileAvatarUrl.UPLOAD_PATH + "{avatarId}", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> image(@PathVariable UUID avatarId) {
        // 公开链接可以分享，但换图或停用后，代理和浏览器都需要重新核对可见性。
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(avatars.currentImage(avatarId));
    }
}
