package com.studentunion.catalog.web.admin;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.CityCode;

/**
 * 档案与专区的运营理由在各成功项的事务中随审计保存。
 * @param reason 操作者填写的 1–500 字非空白理由
 * @param cityCode 可选的目标城市，按各目标实际归属核对
 * @param items 各档案或专区的 UUID 及已读版本
 */
public record CatalogBatchReasonRequest(
        @NotBlank @Size(min = 1, max = 500) String reason,
        @Nullable @Pattern(regexp = CityCode.REGEX) String cityCode,
        @NotNull @Size(min = 1, max = BatchExecutionSupport.MAX_BATCH_SIZE) List<@NotNull @Valid VersionedTarget<UUID>> items) {
    /** 以请求正文核对归属，省略时允许按标识跨城操作。 */
    public @Nullable CityCode city() {
        return cityCode == null ? null : new CityCode(cityCode);
    }
}
