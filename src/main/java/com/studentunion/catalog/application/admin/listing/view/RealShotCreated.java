package com.studentunion.catalog.application.admin.listing.view;

import java.util.UUID;

/** 记录与私有原件成功关联后的资源标识和档案新版本。 */
public record RealShotCreated(UUID mediaId, long version) {
}
