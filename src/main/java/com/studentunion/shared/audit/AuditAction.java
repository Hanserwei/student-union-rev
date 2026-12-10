package com.studentunion.shared.audit;

import java.util.Objects;

/**
 * 后台审计中不可拆分的动作和目标定义，编码会进入历史台账。
 *
 * @param target 定义该动作所属模块与数据库目标类型的常量
 * @param code 既有审计动作编码，写入和筛选使用同一拼写
 */
public record AuditAction(
        AuditTarget target,
        String code) {
    /** 每个可登记的动作都须有明确的目标。 */
    public AuditAction {
        Objects.requireNonNull(target);
        Objects.requireNonNull(code);
    }
}
