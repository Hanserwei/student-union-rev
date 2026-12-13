package com.studentunion.catalog.web.review;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.listing.ReviewFindings;
import com.studentunion.shared.batch.VersionedTarget;

import static com.studentunion.shared.batch.BatchExecutionSupport.MAX_BATCH_SIZE;

/**
 * 两项人工确认适用于本次勾选的所有档案版本，仅用于核验，不触发发布。
 *
 * @param items 按提交顺序排列的 1–100 份档案，每项包含不重复的档案标识及已读的非负版本号
 * @param contentLawful 审核人员是否确认本批档案的内容均合法
 * @param publicationAuthorized 审核人员是否确认本批档案均已取得发布授权
 * @param note 随每条通过决定写入审计的可选备注，最多 500 字，省略或全为空白时为 null
 */
record ListingBatchVerificationRequest(
        // Springdoc 按 @Size 生成数组下界，仅用 @NotEmpty 会导出 minItems = 0。
        @NotNull @NotEmpty @Size(min = 1, max = MAX_BATCH_SIZE) List<@NotNull @Valid VersionedTarget<UUID>> items,
        @NotNull Boolean contentLawful,
        @NotNull Boolean publicationAuthorized,
        @Nullable @Size(max = 500) String note) {

    ListingBatchVerificationRequest {
        if (note != null && note.isBlank()) {
            note = null;
        }
    }

    ReviewFindings findings() {
        return new ReviewFindings(contentLawful, publicationAuthorized);
    }
}
