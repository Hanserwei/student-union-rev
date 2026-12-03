/**
 * 地区与站点配置限界上下文。负责地区有效性及站点配置的领域规则，
 * 仅依赖 shared，并通过公开契约向其他模块提供地区信息。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Regions and site configuration",
        allowedDependencies = {"shared"})
package com.studentunion.region;
