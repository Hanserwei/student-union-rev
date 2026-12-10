package com.studentunion.incentive.domain.badge;

import java.time.Instant;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;

/** 徽章编码与级别固定；变更门槛时须在持有全部四级规则锁的事务中检查相邻级别。 */
@Table("badge_definition")
public final class BadgePolicy {
    @Id
    private final String code;
    private final int tierLevel;
    private String name;
    private String description;
    private long requiredReputation;
    private String iconKey;
    private boolean enabled;
    @Version
    private @Nullable Long version;
    @LastModifiedDate
    private @Nullable Instant modifiedAt;
    @LastModifiedBy
    private @Nullable String modifiedBy;

    BadgePolicy(String code, int tierLevel, String name, String description, long requiredReputation,
            String iconKey, boolean enabled) {
        this.code = code;
        this.tierLevel = tierLevel;
        this.name = name;
        this.description = description;
        this.requiredReputation = requiredReputation;
        this.iconKey = iconKey;
        this.enabled = enabled;
    }

    /**
     * 校验调用方版本和完整四级阶梯后替换字典配置。
     * @throws ConflictException 页面版本落后于持久化版本
     * @throws BusinessException 基础门槛非零或会与其他级别交叉
     */
    public void revise(BadgeRevision revision, long expectedVersion, Iterable<BadgePolicy> ladder) {
        if (!Objects.equals(version, expectedVersion)) {
            throw new ConflictException("徽章版本已变更");
        }
        if (revision.threshold() < 0 || tierLevel == 1 && revision.threshold() != 0 || revision.name().isBlank()
                || revision.description().isBlank() || revision.iconKey().isBlank()) {
            throw new BusinessException("徽章资料不完整或基础门槛无效");
        }
        for (BadgePolicy other : ladder) {
            if (other.tierLevel < tierLevel && other.requiredReputation >= revision.threshold()
                    || other.tierLevel > tierLevel && other.requiredReputation <= revision.threshold()) {
                throw new BusinessException("四级徽章信誉门槛须严格递增");
            }
        }
        this.name = revision.name();
        this.description = revision.description();
        this.requiredReputation = revision.threshold();
        this.iconKey = revision.iconKey();
        this.enabled = revision.enabled();
    }

    /** 固定徽章编码。 */
    public String code() { return code; }
    /** 跨级门槛约束及运营审计使用的级别。 */
    public int tierLevel() { return tierLevel; }
    /** 持久化后供下一次修改使用的版本。 */
    public long version() { return Objects.requireNonNull(version); }
}
