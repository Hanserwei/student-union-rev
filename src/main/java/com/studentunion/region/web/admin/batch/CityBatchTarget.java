package com.studentunion.region.web.admin.batch;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.CityCode;

/**
 * 运营人员选中的城市站点及其版本。
 *
 * @param code 城市站点的唯一代码，由 1 至 16 个小写 ASCII 字母或数字组成
 * @param expectedVersion 操作者最后读取的非负站点版本，用于检测并发修改
 */
record CityBatchTarget(@NotNull @Pattern(regexp = CityCode.REGEX) String code,
        @NotNull @PositiveOrZero Long expectedVersion) {

    VersionedTarget<String> target() {
        return new VersionedTarget<>(code, expectedVersion);
    }
}
