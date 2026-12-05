package com.studentunion;

import java.time.Instant;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;

/**
 * 测试用审计映射对象，未分配 ID 表示新对象，审计字段由 JDBC 的实体回调填充。
 *
 * @param id 审计样本的数据库主键，保存前为空使 JDBC 判定为新增
 * @param createdBy 创建样本时的审计主体，首次保存前为空
 * @param createdAt JDBC 首次保存样本时写入的 UTC 时刻，保存前为空
 * @param modifiedBy 最近一次保存的审计主体，审计回调执行前为空
 * @param modifiedAt 最近一次 JDBC 审计回调记录的 UTC 修改时刻，保存前为空
 */
record AuditingProbe(
        @Id @Nullable Long id,
        @CreatedBy @Nullable String createdBy,
        @CreatedDate @Nullable Instant createdAt,
        @LastModifiedBy @Nullable String modifiedBy,
        @LastModifiedDate @Nullable Instant modifiedAt) {
}
