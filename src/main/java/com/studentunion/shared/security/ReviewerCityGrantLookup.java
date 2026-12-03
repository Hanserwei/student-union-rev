package com.studentunion.shared.security;

import java.util.Set;
import java.util.UUID;

/** 由授权管理方实现的动态分城授权端口。审核请求按当前分配读取，不缓存跨请求的角色或授权。 */
@FunctionalInterface
public interface ReviewerCityGrantLookup {
    /** 返回该审核员当前获分配的城市代码，无分配时返回空集合。 */
    Set<String> grantedCities(UUID reviewerUserId);
}
