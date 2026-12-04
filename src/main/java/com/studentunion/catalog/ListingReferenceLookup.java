package com.studentunion.catalog;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** 供已校验对象权限的后台用例解释档案引用，覆盖所有发布与核验状态。 */
public interface ListingReferenceLookup {

    /** 按稳定标识批量返回最小展示信息；不存在的标识没有对应条目。 */
    Map<UUID, ListingIdentitySummary> findIdentities(Collection<UUID> listingIds);
}
