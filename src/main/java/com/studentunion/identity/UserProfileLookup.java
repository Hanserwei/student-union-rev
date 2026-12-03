package com.studentunion.identity;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 作者公开资料读取端口，仅提供有效账号获准展示的字段。 */
public interface UserProfileLookup {
    /** 批量读取有效作者；缺失或已停用的账号不进入结果。 */
    Map<UUID, PublicAuthorSummary> findPublicAuthors(Collection<UUID> userIds);

    /** 读取单个有效作者，账号不可见时返回空。 */
    default Optional<PublicAuthorSummary> findPublicAuthor(UUID userId) {
        return Optional.ofNullable(findPublicAuthors(List.of(userId)).get(userId));
    }
}
