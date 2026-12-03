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

/** 一次运营修订覆盖卡片与两类规则，城市来自请求的显式字段。 */
public record CollectionRevision(CityCode city, String slug, String title, String description, @Nullable String coverUrl,
        RuleMode ruleMode, int sortOrder, Set<UUID> tagIds, Map<UUID, Integer> manualListings) {
    /** 固化提交的集合，保证归属校验与聚合替换使用相同的成员快照。 */
    public CollectionRevision {
        tagIds = Set.copyOf(tagIds);
        manualListings = Map.copyOf(manualListings);
    }

    /** 接受有序选入项；同一档案的多个顺序会产生歧义，拒绝重复提交。 */
    public static CollectionRevision from(String city, String slug, String title, @Nullable String description,
            @Nullable String coverUrl, RuleMode mode, int sortOrder, @Nullable Set<UUID> tagIds,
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
