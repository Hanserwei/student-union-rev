package com.studentunion.catalog.web.admin.listing;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.studentunion.catalog.application.bundle.media.MemberMediaStagingService;
import com.studentunion.catalog.domain.profile.StagedMemberMedia;
import com.studentunion.shared.security.CurrentUserResolver;

/** 尚无档案标识的迁移原件独立于日常实拍增删接口，不接收客户端城市或核验状态。 */
@RestController
@RequestMapping("/api/v1/admin/listings/import-media")
class ListingImportMediaController {
    private static final String DESCRIPTION = "仅限上传管理员在过期前凭 stagedMemberMediaId 认领一次。按签名识别，图片最多 10 MiB，视频最多 50 MiB。";
    private final MemberMediaStagingService staging;
    private final CurrentUserResolver actors;

    ListingImportMediaController(MemberMediaStagingService staging, CurrentUserResolver actors) {
        this.staging = staging;
        this.actors = actors;
    }

    @Operation(operationId = "stageListingMemberMedia", summary = "暂存导入专用会员实拍", description = DESCRIPTION)
    @PostMapping(value = "/member", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    StagedMemberMedia stage(@RequestPart MultipartFile file) {
        return staging.stage(file.getResource(), actors.resolve());
    }
}
