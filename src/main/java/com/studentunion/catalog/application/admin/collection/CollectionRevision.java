package com.studentunion.catalog.application.admin.collection;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.collection.RuleMode;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;

/**
 * 一次运营修订覆盖卡片与两类规则，城市来自请求的显式字段。
 *
 * @param city 本次专区修订的目标城市，限定手工成员的归属
 * @param slug 所属城市内唯一的专区路径段，供公开详情导航
 * @param title 面向访客展示的专区标题
 * @param description 专区入口及详情中展示的专题说明
 * @param coverUrl 专区封面的公开媒体地址，未配置时为空
 * @param ruleMode 专区成员的选取方式，可按标签规则、手工选入或合并两种来源
 * @param sortOrder 专区入口的非负展示顺序，数值越小越靠前
 * @param tagIds 规则选入所需的标签标识，空规则没有标签匹配结果
 * @param manualListings 手工选入的同城档案标识到非负展示顺序的映射
 */
public record CollectionRevision(
        CityCode city,
        String slug,
        String title,
        String description,
        @Nullable String coverUrl,
        RuleMode ruleMode,
        @Nullable Integer sortOrder,
        Set<UUID> tagIds,
        Map<UUID, Integer> manualListings) {
    /** 固化提交的集合，保证归属校验与聚合替换使用相同的成员快照。 */
    public CollectionRevision {
        tagIds = Set.copyOf(tagIds);
        manualListings = Map.copyOf(manualListings);
    }

    /** 接受有序选入项；同一档案的多个顺序会产生歧义，拒绝重复提交。 */
    public static CollectionRevision from(String city, String slug, String title, @Nullable String description,
            @Nullable String coverUrl, RuleMode mode, @Nullable Integer sortOrder, @Nullable Set<UUID> tagIds,
            @Nullable List<CollectionSelection> selections) {
        Map<UUID, Integer> manual = new HashMap<>();
        if (selections != null) {
            for (CollectionSelection selection : selections) {
                if (manual.put(selection.listingId(), selection.sortOrder()) != null) {
                    throw new BusinessException("同一档案不能重复选入");
                }
            }
        }
        return new CollectionRevision(new CityCode(city), slug, title, description == null ? "" : description,
                coverUrl, mode, sortOrder, tagIds == null ? Set.of() : tagIds, manual);
    }
}
