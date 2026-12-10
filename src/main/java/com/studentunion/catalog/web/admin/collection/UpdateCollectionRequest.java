package com.studentunion.catalog.web.admin.collection;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.collection.CollectionPresentation;
import com.studentunion.catalog.application.admin.collection.CollectionRevision;
import com.studentunion.catalog.application.admin.collection.CollectionSelection;
import com.studentunion.catalog.domain.collection.RuleMode;

/**
 * 整包替换专区，版本来自运营人员上次读取的完整详情。
 *
 * @param cityCode 专区所属城市代码，手工选入的档案须归属同城
 * @param slug 所属城市内唯一的专区路径段，供公开详情导航
 * @param title 面向访客展示的专区标题
 * @param description 专区展示说明，省略时使用空字符串
 * @param coverUrl 专区封面的公开媒体地址，未配置时为空
 * @param ruleMode 专区成员的选取方式，可按标签规则、手工选入或合并两种来源
 * @param sortOrder 专区入口的非负展示顺序，越小越靠前，省略时保留原值
 * @param tagIds 标签规则使用的字典标识，省略时按空规则保存
 * @param manualListings 手工选入的同城档案及其顺序，省略时按空集合保存
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 */
record UpdateCollectionRequest(
        @NotBlank String cityCode,
        @NotBlank String slug,
        @NotBlank String title,
        @Nullable String description,
        @Nullable String coverUrl,
        @NotNull RuleMode ruleMode,
        @Schema(description = "省略时保留专区原有序号。") @PositiveOrZero @Nullable Integer sortOrder,
        @Nullable Set<@NotNull UUID> tagIds,
        @Nullable List<@NotNull @Valid CollectionSelection> manualListings,
        @NotNull @PositiveOrZero Long expectedVersion) {

    CollectionRevision revision() {
        return CollectionRevision.from(cityCode,
                new CollectionPresentation(slug, title, description, coverUrl, sortOrder), ruleMode, tagIds,
                manualListings);
    }
}
