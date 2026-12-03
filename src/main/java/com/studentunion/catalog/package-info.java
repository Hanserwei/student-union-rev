/**
 * 车库档案与检索限界上下文。负责档案的合规审核、可见性与搜索投影，
 * 仅依赖 shared 和 region 的公开契约。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Garage catalog",
        allowedDependencies = {"shared", "region"})
package com.studentunion.catalog;
