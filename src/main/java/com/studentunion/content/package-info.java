/**
 * 公告、FAQ、通知条与娱乐内容限界上下文。负责站点内容的发布和可见性，
 * 通过 shared 的基础设施与 region 的公开地区契约协作。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Public content",
        allowedDependencies = {"shared", "region"})
package com.studentunion.content;
