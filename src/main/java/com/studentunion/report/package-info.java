/**
 * 公开报告与人工审核限界上下文。负责成年主体合规审查、报告审核流和公开投影，
 * 仅通过 shared、catalog、media、identity 的公开契约协作。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Reports and review",
        allowedDependencies = {"shared", "catalog", "media", "identity"})
package com.studentunion.report;
