/**
 * 媒体资产限界上下文。负责资产访问级别和私有审核凭证的存储授权，
 * 仅依赖 shared，向其他模块公开必要的资产访问契约。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Media assets",
        allowedDependencies = {"shared"})
package com.studentunion.media;
