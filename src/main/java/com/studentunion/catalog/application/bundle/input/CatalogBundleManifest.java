package com.studentunion.catalog.application.bundle.input;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;

/**
 * schemaVersion 为 1 的不可变任务配置。档案数组由解析器按行消费，不作为集合常驻堆内存。
 * @param cityCode 导入站点，由显式参数或清单决定
 * @param autoCreateDictionaries 是否仅补缺字典，默认关闭
 * @param fallbackDistrictCode 两种行政区标识均缺失时的兜底编码，未指定时拒绝缺区档案
 * @param mediaPolicy 未显式指定可见性时的分配策略
 * @param dryRun 是否只做预检，仅由任务参数开启
 * @param dictionaries 供解析或预置的地名、分组和标签
 */
public record CatalogBundleManifest(CityCode cityCode, boolean autoCreateDictionaries,
        @Nullable String fallbackDistrictCode, MediaPolicy mediaPolicy, boolean dryRun, BundleFields dictionaries) {
    private static final Set<String> PARAMETERS = Set.of("cityCode", "autoCreateDictionaries",
            "fallbackDistrictCode", "mediaPolicy", "dryRun");

    /** 提交时拒绝拼错的预检开关，防止预期预检的任务实际写入。 */
    public static Map<String, String> overrides(Map<String, String> query) {
        if (!PARAMETERS.containsAll(query.keySet()))
            throw new BusinessException("不支持的资料包导入参数");
        for (String field : List.of("autoCreateDictionaries", "dryRun")) {
            if (query.containsKey(field) && !Set.of("true", "false").contains(query.get(field)))
                throw new BusinessException(field + " 只能为 true 或 false");
        }
        if (query.containsKey("cityCode"))
            city(query.get("cityCode"));
        if (query.containsKey("mediaPolicy"))
            MediaPolicy.parse(query.get("mediaPolicy"));
        String fallback = query.get("fallbackDistrictCode");
        if (fallback != null && (fallback.isBlank() || fallback.length() > 256
                || fallback.chars().anyMatch(Character::isISOControl)))
            throw new BusinessException("无效的兜底区编码");
        return Map.copyOf(query);
    }

    static CatalogBundleManifest resolve(BundleFields header, Map<String, String> query) {
        header.only("schemaVersion", "cityCode", "options", "dictionaries");
        if (header.integer("schemaVersion", 0) != 1)
            throw new BusinessException("仅支持 schemaVersion 为 1 的清单");
        BundleFields options = header.object("options").only("autoCreateDictionaries", "fallbackDistrictCode",
                "mediaPolicy", "duplicatePolicy");
        if (options.node().has("duplicatePolicy") && !"SKIP_AND_REPORT".equals(options.required("duplicatePolicy")))
            throw new BusinessException("duplicatePolicy 仅支持 SKIP_AND_REPORT");
        String defaultPolicy = Objects.requireNonNullElse(options.text("mediaPolicy"),
                MediaPolicy.COVER_PUBLIC_REST_MEMBER.name());
        String auto = String.valueOf(options.flag("autoCreateDictionaries", false));
        return new CatalogBundleManifest(city(query.getOrDefault("cityCode", header.description("cityCode"))),
                Boolean.parseBoolean(query.getOrDefault("autoCreateDictionaries", auto)),
                query.getOrDefault("fallbackDistrictCode", options.text("fallbackDistrictCode")),
                MediaPolicy.parse(query.getOrDefault("mediaPolicy", defaultPolicy)),
                Boolean.parseBoolean(query.get("dryRun")),
                header.object("dictionaries").only("districts", "tagGroups", "tags"));
    }

    private static CityCode city(String code) {
        if (!code.matches(CityCode.REGEX))
            throw new BusinessException("cityCode 必须为 1 至 16 位小写字母或数字");
        return new CityCode(code);
    }
}
