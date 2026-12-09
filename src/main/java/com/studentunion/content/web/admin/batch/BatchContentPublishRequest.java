package com.studentunion.content.web.admin.batch;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.jspecify.annotations.Nullable;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.CityCode;

/**
 * 供公告与娱乐文章逐项发布使用的运营请求。
 *
 * @param cityCode 用于核对稿件归属的城市代码，省略时按稿件标识定位
 * @param publishedAt 本批稿件开始公开的 UTC 时刻，省略时各项使用服务端的当前时刻
 * @param items 1 至 100 份待发布稿件的 UUID 和已读版本，每份稿件独立提交
 */
record BatchContentPublishRequest(
        @Nullable @Pattern(regexp = CityCode.REGEX) String cityCode,
        @Nullable Instant publishedAt,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@Valid VersionedTarget<UUID>> items) {}
