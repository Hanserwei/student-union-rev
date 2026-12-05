package com.studentunion.catalog.application.admin.listing.view;

import java.util.UUID;

/**
 * 记录与私有原件成功关联后的资源标识和档案新版本。
 *
 * @param mediaId 本次附加到档案的私有实拍标识，用于后续授权读取或移除
 * @param version 新增实拍并保存关联后，所属档案的乐观锁版本号
 */
public record RealShotCreated(UUID mediaId, long version) {
}
