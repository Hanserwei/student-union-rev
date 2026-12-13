package com.studentunion.catalog.application.bundle.input;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.error.BusinessException;

/**
 * 每项素材只允许一个来源，私有原件不接受公开缩略图。
 * @param declaredType 声明类别，纯链接必填，提供字节时与实测值核对
 * @param accessLevel 仅限公开或会员，缺省由清单策略决定
 * @param bundlePath 受管包内相对路径，非本地来源为空
 * @param publicUrl 已有公开地址，非链接来源为空
 * @param thumbnailUrl 可选公开缩略图
 * @param stagedMemberMediaId 预上传的私有标识，非暂存来源为空
 */
public record BundleMediaInput(@Nullable MediaType declaredType, @Nullable AccessLevel accessLevel,
        @Nullable String bundlePath, @Nullable String publicUrl, @Nullable String thumbnailUrl,
        @Nullable UUID stagedMemberMediaId) {

    /** 在尝试读取文件或认领暂存记录之前检查互斥与来源字段。 */
    public static BundleMediaInput parse(BundleFields fields) {
        fields.only("declaredType", "accessLevel", "bundlePath", "publicUrl", "thumbnailUrl", "stagedMemberMediaId");
        String path = fields.text("bundlePath");
        String url = fields.text("publicUrl");
        String staged = fields.text("stagedMemberMediaId");
        if ((path != null ? 1 : 0) + (url != null ? 1 : 0) + (staged != null ? 1 : 0) != 1)
            throw new BusinessException("bundlePath、publicUrl、stagedMemberMediaId 必须三选一");
        MediaType type = fields.text("declaredType") == null ? null : fields.choice("declaredType", MediaType.class);
        if (type == null && url != null)
            throw new BusinessException("公开链接必须指定 declaredType");
        AccessLevel access = fields.text("accessLevel") == null
                ? null
                : fields.choice("accessLevel", AccessLevel.class);
        return new BundleMediaInput(type, access, path, PublicMediaUrl.optional(url),
                PublicMediaUrl.optional(fields.text("thumbnailUrl")), staged == null ? null : identifier(staged));
    }

    /** 首张图片的位置由实测类型决定，单项覆盖不会把其他私有素材自动提升为封面。 */
    public AccessLevel access(MediaPolicy policy, MediaType actual, boolean firstImage) {
        if (declaredType != null && declaredType != actual)
            throw new BusinessException("declaredType 与原件签名不一致");
        AccessLevel access = accessLevel != null
                ? accessLevel
                : (policy == MediaPolicy.ALL_PUBLIC || firstImage ? AccessLevel.PUBLIC : AccessLevel.MEMBER_ONLY);
        if (access == AccessLevel.MEMBER_ONLY && (publicUrl != null || thumbnailUrl != null))
            throw new BusinessException("会员实拍不允许公开原件或缩略图地址");
        if (access == AccessLevel.PUBLIC && stagedMemberMediaId != null)
            throw new BusinessException("暂存实拍只能绑定为 MEMBER_ONLY");
        if (access != AccessLevel.PUBLIC && access != AccessLevel.MEMBER_ONLY)
            throw new BusinessException("图库不允许审核凭证");
        return access;
    }

    private static UUID identifier(String text) {
        try {
            UUID id = UUID.fromString(text);
            if (id.toString().equalsIgnoreCase(text))
                return id;
        } catch (IllegalArgumentException invalid) {
            // 不将原始标识或底层异常写入回执。
        }
        throw new BusinessException("stagedMemberMediaId 必须是 UUID");
    }
}
