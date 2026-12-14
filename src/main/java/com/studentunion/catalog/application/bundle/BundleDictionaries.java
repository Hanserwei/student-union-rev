package com.studentunion.catalog.application.bundle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.bundle.input.BundleFields;
import com.studentunion.catalog.domain.listing.DistrictId;
import com.studentunion.catalog.infrastructure.bundle.BundleTag;
import com.studentunion.region.DistrictSummary;
import com.studentunion.shared.error.BusinessException;

/** 每个任务一份代码与名称索引；名称存在歧义时绝不按数据库返回顺序猜测。 */
final class BundleDictionaries {
    private final Map<String, UUID> districtCodes = new HashMap<>();
    private final Map<String, List<UUID>> districtNames = new HashMap<>();
    private final Map<String, UUID> tagCodes = new HashMap<>();
    private final Map<TagName, List<UUID>> tagNames = new HashMap<>();

    BundleDictionaries(List<DistrictSummary> districts) {
        for (DistrictSummary district : districts) {
            districtCodes.put(district.code(), district.id());
            districtNames.computeIfAbsent(district.name(), _ -> new ArrayList<>()).add(district.id());
        }
    }

    void addTag(BundleTag tag) {
        tagCodes.put(tag.code(), tag.id());
        tagNames.computeIfAbsent(new TagName(tag.groupCode(), tag.name()), _ -> new ArrayList<>()).add(tag.id());
    }

    boolean containsTag(String code) { return tagCodes.containsKey(code); }

    /** 只有两个标识均缺失才允许兜底，显式填错行政区不应悄悄换区。 */
    DistrictId district(BundleFields row, @Nullable String fallback) {
        String code = row.description("districtCode");
        String name = row.description("districtName");
        if (code.isBlank() && name.isBlank() && fallback != null)
            code = fallback;
        if (districtCodes.containsKey(code))
            return new DistrictId(districtCodes.get(code));
        List<UUID> matches = districtNames.getOrDefault(name, List.of());
        if (matches.size() == 1)
            return new DistrictId(matches.getFirst());
        if (matches.size() > 1)
            throw new BusinessException("行政区名称不唯一，请填写有效的 districtCode");
        throw new BusinessException("未找到同城启用行政区，请核对 districtCode、districtName 或兜底区");
    }

    /** 合并编码和组内名称两种引用。一次列出所有缺失或歧义标签供管理员修订。 */
    Set<UUID> tags(BundleFields row) {
        Set<String> missing = new LinkedHashSet<>();
        Set<UUID> ids = new LinkedHashSet<>();
        for (String code : row.strings("tagCodes")) {
            UUID id = tagCodes.get(code);
            if (id == null)
                missing.add(code);
            else
                ids.add(id);
        }
        for (BundleFields tag : row.objects("tagNames")) {
            tag.only("groupCode", "name");
            var key = new TagName(tag.required("groupCode"), tag.required("name"));
            List<UUID> matches = tagNames.getOrDefault(key, List.of());
            if (matches.size() == 1)
                ids.add(matches.getFirst());
            else
                missing.add(key.group() + "/" + key.name());
        }
        if (!missing.isEmpty())
            throw new BusinessException("未知或不唯一的标签：" + String.join("、", missing));
        return ids;
    }

    /**
     * @param group 所属组编码
     * @param name 组内展示名
     */
    private record TagName(String group, String name) {}
}
