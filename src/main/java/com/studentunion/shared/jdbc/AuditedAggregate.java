package com.studentunion.shared.jdbc;

import java.time.Instant;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;

/** 预分配标识的 JDBC 聚合共用的并发控制与审计元数据，由仓储在保存时维护。 */
public abstract class AuditedAggregate {

    // 初始 null 使仓储按 INSERT 处理，即便聚合已持有业务主键。
    @Version private @Nullable Long version;
    @CreatedBy private @Nullable String createdBy;
    @CreatedDate private @Nullable Instant createdAt;
    @LastModifiedBy private @Nullable String modifiedBy;
    @LastModifiedDate private @Nullable Instant modifiedAt;

    /** 返回服务端首次保存聚合的时间，尚未写入数据库时为空。 */
    public @Nullable Instant createdAt() {
        return createdAt;
    }

    /** 返回最近一次持久化的乐观锁版本，尚未保存的聚合为空。 */
    public @Nullable Long version() {
        return version;
    }
}
