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
 */
record AuditingProbe(
        @Id @Nullable Long id,
        @CreatedBy @Nullable String createdBy,
        @CreatedDate @Nullable Instant createdAt,
        @LastModifiedBy @Nullable String modifiedBy,
        @LastModifiedDate @Nullable Instant modifiedAt) {
}
