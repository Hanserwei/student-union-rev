/**
 * 媒体资产限界上下文。负责访问级别、私有审核凭证授权，以及管理端公开媒体上传。
 * 根包提供独立的公开对象存储 SPI，模块仅依赖 shared。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Media assets",
        allowedDependencies = {"shared"})
package com.studentunion.media;
