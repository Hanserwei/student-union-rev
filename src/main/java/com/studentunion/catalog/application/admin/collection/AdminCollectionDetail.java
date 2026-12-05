package com.studentunion.catalog.application.admin.collection;

import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.collection.RuleMode;

/**
 * 专区后台完整规则，手工选入项包含尚未公开的同城档案。
 *
 * @param id 城市专区的稳定标识，后台操作据此定位目标
 * @param cityCode 专区所属城市代码，手工选入的档案须归属同城
 * @param slug 所属城市内唯一的专区路径段，供公开详情导航
 * @param title 面向访客展示的专区标题
 * @param description 专区入口及详情中展示的专题说明
 * @param coverUrl 专区封面的公开 HTTPS 地址，未配置时为空
 * @param ruleMode 专区成员的选取方式，可按标签规则、手工选入或合并两种来源
 * @param sortOrder 专区入口的非负展示顺序，数值越小越靠前
 * @param publishStatus 工作台记录的发布状态，区分草稿、已发布及已撤下
 * @param version 当前聚合的持久化版本，客户端修订同一对象时以此值校验并发更新
 * @param tagIds 规则选入所需的标签标识，空规则没有标签匹配结果
 * @param manualListings 运营人员手工选入的同城档案及其展示顺序
 */
public record AdminCollectionDetail(
        UUID id,
        String cityCode,
        String slug,
        String title,
        String description,
        @Nullable String coverUrl,
        RuleMode ruleMode,
        int sortOrder,
        PublishStatus publishStatus,
        long version,
        List<UUID> tagIds,
        List<CollectionSelection> manualListings) {
}
