package com.studentunion.content.web.admin;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonDeserialize;

import com.studentunion.shared.order.OrderItem;

/** 城市字段必须出现，显式 null 指全站稿件。每个批次仅能处理同一归属的内容。 */
@Schema(description = "仅调整同一作用域的稿件。id 不得重复，公告必须已置顶，其目标置顶序号使用 sortOrder。")
record ContentOrderRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "显式 null 为全站，否则仅包括该城市。")
        @JsonDeserialize(using = ExplicitCityScopeDeserializer.class) @Nullable String cityCode,
        @NotEmpty List<@NotNull @Valid OrderItem> items) {}
