package com.studentunion.incentive.domain.account;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** 单条不可变流水的追踪依据；业务键须由服务端按事实生成，重试时保持相同。 */
public record PostingReference(String key, UUID referenceId, Instant occurredAt) {
    /** 空白键不能用于去重。 */
    public PostingReference {
        if (Objects.requireNonNull(key, "幂等键不能为空").isBlank()) {
            throw new IllegalArgumentException("幂等键不能为空白");
        }
        Objects.requireNonNull(referenceId, "来源标识不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
