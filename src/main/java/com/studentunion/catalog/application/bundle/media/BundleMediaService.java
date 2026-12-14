package com.studentunion.catalog.application.bundle.media;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.studentunion.catalog.application.bundle.input.BundleMediaInput;
import com.studentunion.catalog.application.bundle.input.MediaPolicy;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.catalog.domain.profile.StagedMediaClaim;
import com.studentunion.catalog.infrastructure.bundle.BundleSource;
import com.studentunion.catalog.infrastructure.gallery.BundleMediaFile;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.media.PublicMediaUsage;
import com.studentunion.shared.media.PublicMediaWriter;

/** 依实际文件类型分配访问级别。公开链接不发起网络请求，私有暂存原件始终保留在专属目录。 */
@Service
public final class BundleMediaService {
    private final PublicMediaWriter publicFiles;
    private final MemberMediaStorage privateFiles;
    private final MemberMediaStagingService staging;

    BundleMediaService(PublicMediaWriter publicFiles, MemberMediaStorage privateFiles,
            MemberMediaStagingService staging) {
        this.publicFiles = publicFiles;
        this.privateFiles = privateFiles;
        this.staging = staging;
    }

    /**
     * 逐项核对来源、访问级别与签名，预检时只模拟绑定，不为 ZIP 素材伪造公开地址。
     * @throws BusinessException 原件失效、来源与可见性不匹配或文件不可读
     */
    public Set<ListingMedia> resolve(List<BundleMediaInput> inputs, BundleSource source,
            MediaPolicy policy, UUID owner, BundleMediaMode mode) {
        Set<ListingMedia> gallery = new HashSet<>();
        boolean imageSeen = false;
        for (int i = 0; i < inputs.size(); ++i) {
            BundleMediaInput input = inputs.get(i);
            MediaType type = type(input, source, owner, mode);
            AccessLevel access = input.access(policy, type, !imageSeen && type == MediaType.IMAGE);
            imageSeen |= type == MediaType.IMAGE;
            UUID id = Objects.requireNonNullElseGet(input.stagedMemberMediaId(), UUID::randomUUID);
            String url = input.publicUrl();
            if (input.bundlePath() != null) {
                BundleMediaFile file = source.asset(input.bundlePath());
                if (access == AccessLevel.PUBLIC)
                    publicFiles.checkSize(file.inspected());
                else
                    privateFiles.checkSize(type.name(), file.inspected().sizeBytes());
                if (mode != BundleMediaMode.CHECK_ONLY) {
                    source.reserve(file);
                }
                if (mode != BundleMediaMode.IMPORT) {
                    continue;
                }
                try (InputStream content = source.content(input.bundlePath())) {
                    if (access == AccessLevel.PUBLIC)
                        url = publicFiles.put(PublicMediaUsage.LISTING_PUBLIC, file.inspected(), content);
                    else
                        privateFiles.writeTransactional(id, type.name(), content, null);
                } catch (IOException unavailable) {
                    throw new BusinessException("无法读取 bundlePath 原件");
                }
            }
            gallery.add(new ListingMedia(id, access, type, url, input.thumbnailUrl(), i, false));
        }
        return gallery;
    }

    private MediaType type(BundleMediaInput input, BundleSource source, UUID owner, BundleMediaMode mode) {
        if (input.bundlePath() != null)
            return source.asset(input.bundlePath()).type();
        if (input.stagedMemberMediaId() != null) {
            var claim = new StagedMediaClaim(input.stagedMemberMediaId(), owner);
            return mode == BundleMediaMode.IMPORT ? staging.claim(claim) : staging.preview(claim);
        }
        return Objects.requireNonNull(input.declaredType());
    }
}
