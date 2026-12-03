/**
 * 开放的共享模块，提供通用领域原语、错误契约、时间、JDBC 和 Web 安全基础设施。
 * 所有业务模块均可复用这些能力，共享模块禁止依赖业务模块。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(
        displayName = "Shared infrastructure",
        type = org.springframework.modulith.ApplicationModule.Type.OPEN,
        allowedDependencies = {})
package com.studentunion.shared;
