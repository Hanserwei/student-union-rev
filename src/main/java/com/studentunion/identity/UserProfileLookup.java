package com.studentunion.identity;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 账号归属与作者公开资料的只读端口，停用账号仍可核对历史账本归属。 */
public interface UserProfileLookup {
    /** 检查账号行是否存在，包含已停用账号，供历史账务调整核验归属。 */
    boolean accountExists(UUID userId);

    /** 批量读取有效作者；缺失或已停用的账号不进入结果。 */
    Map<UUID, PublicAuthorSummary> findPublicAuthors(Collection<UUID> userIds);

    /** 读取单个有效作者，账号不可见时返回空。 */
    default Optional<PublicAuthorSummary> findPublicAuthor(UUID userId) {
        return Optional.ofNullable(findPublicAuthors(List.of(userId)).get(userId));
    }
}
