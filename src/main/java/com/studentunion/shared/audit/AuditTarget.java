package com.studentunion.shared.audit;

import java.util.Objects;

/**
 * 审计台账按模块和目标类型标识一类资源。
 *
 * @param module 数据库中使用的模块名
 * @param type 数据库中使用的目标类型编码
 */
public record AuditTarget(
        String module,
        String type) {
    /** 模块名和目标类型随历史审计行长期保留。 */
    public AuditTarget {
        Objects.requireNonNull(module);
        Objects.requireNonNull(type);
    }

    /** 为此类资源声明一个使用稳定数据库编码的动作。 */
    public AuditAction action(String code) {
        return new AuditAction(this, code);
    }
}
