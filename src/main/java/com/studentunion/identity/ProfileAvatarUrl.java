package com.studentunion.identity;

import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import com.studentunion.shared.domain.ExternalUrl;

/**
 * 可展示的会员头像。接受经校验的 HTTPS 外链和服务端生成的本站头像路径。
 *
 * @param value 可公开展示的无凭据 HTTPS 地址，或本站头像端点以本次上传 UUID 命名的相对路径
 */
public record ProfileAvatarUrl(String value) {
    /** 上传头像只经此公开端点读取，标识每次替换时重新生成。 */
    public static final String UPLOAD_PATH = "/api/v1/public/avatars/";
    private static final Pattern UPLOAD = Pattern.compile(Pattern.quote(UPLOAD_PATH)
            + "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    /** @throws IllegalArgumentException 头像地址不符合上述两种来源 */
    public ProfileAvatarUrl {
        if (!UPLOAD.matcher(value).matches()) {
            new ExternalUrl(value);
        }
    }

    /** 根据图片的随机版本标识生成可跨环境部署的相对地址。 */
    public static ProfileAvatarUrl uploaded(UUID imageId) {
        return new ProfileAvatarUrl(UPLOAD_PATH + Objects.requireNonNull(imageId));
    }
}
