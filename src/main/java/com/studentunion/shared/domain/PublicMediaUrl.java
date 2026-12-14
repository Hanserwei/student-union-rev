package com.studentunion.shared.domain;

import java.util.Arrays;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.media.MediaFileFormat;
import com.studentunion.shared.media.PublicMediaUsage;

/**
 * 可回填到公开媒体字段的地址。外部来源沿用 HTTPS 外链契约，本站来源只允许上传端点签发的对象键格式。
 *
 * @param value 无凭据的绝对 HTTPS 地址，或本站公开媒体端点下的规范路径
 */
public record PublicMediaUrl(String value) {
    /** 本站公开对象的只读路由，末尾斜杠后是完整对象键。 */
    public static final String LOCAL_PATH_PREFIX = "/api/v1/public/media/";
    /** 本地资源路由模板，用于公开读取映射和不需要城市上下文的资源匹配。 */
    public static final String LOCAL_ROUTE = LOCAL_PATH_PREFIX + "{usage}/{year}/{month}/{fileName}";
    private static final String USAGES = Arrays.stream(PublicMediaUsage.values()).map(PublicMediaUsage::directory)
            .map(Pattern::quote).collect(Collectors.joining("|", "(?:", ")"));
    private static final String EXTENSIONS = Arrays.stream(MediaFileFormat.values()).map(MediaFileFormat::extension)
            .map(Pattern::quote).collect(Collectors.joining("|", "(?:", ")"));
    private static final Pattern OBJECT_KEY = Pattern.compile(USAGES + "/[0-9]{4}/(?:0[1-9]|1[0-2])/"
            + "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}[.]" + EXTENSIONS);

    /** @throws IllegalArgumentException 外部地址违反 HTTPS 契约或本站路径不在白名单内 */
    public PublicMediaUrl {
        Objects.requireNonNull(value, "公开媒体地址不能为空");
        if (value.startsWith("/")) {
            if (!value.startsWith(LOCAL_PATH_PREFIX) || !isObjectKey(value.substring(LOCAL_PATH_PREFIX.length()))) {
                throw new IllegalArgumentException("本站公开媒体地址格式无效");
            }
        } else {
            new ExternalUrl(value);
        }
    }

    /** 对原始对象键做全串匹配，拒绝编码分隔符、相对路径、查询和片段。 */
    public static boolean isObjectKey(String key) {
        return OBJECT_KEY.matcher(key).matches();
    }

    /**
     * 校验可缺省的公开封面或缩略图，保留其原始编码及无图状态。
     * @throws IllegalArgumentException 已填写的地址违反公开媒体契约
     */
    public static @Nullable String optional(@Nullable String value) {
        return value == null ? null : new PublicMediaUrl(value).value();
    }
}
