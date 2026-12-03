package com.studentunion.auction.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 场次是串行化出价与结算的聚合根；时间区间左闭右开，所有判断使用取得行锁后的时刻。 */
@Table("auction_session")
public final class AuctionSession extends AuditedAggregate {
    @Id private final UUID id;
    private final String title;
    private final String itemDescription;
    private final String rulesText;
    private final String noticeText;
    private final @Nullable String coverUrl;
    @Embedded.Empty private final AuctionRules rules;
    private final Instant startsAt;
    private final Instant scheduledEndsAt;
    private Instant effectiveEndsAt;
    private int totalExtendedSeconds;
    private AuctionStatus status;
    private @Nullable Long highestBidAmount;
    @Embedded.Nullable private @Nullable BidderId highestBidder;
    private int bidCount;
    private @Nullable Instant settledAt;

    @PersistenceCreator
    private AuctionSession(UUID id, String title, String itemDescription, String rulesText, String noticeText,
            @Nullable String coverUrl, AuctionRules rules, Instant startsAt, Instant scheduledEndsAt) {
        this.id = Objects.requireNonNull(id);
        this.title = Objects.requireNonNull(title);
        this.itemDescription = Objects.requireNonNull(itemDescription);
        this.rulesText = Objects.requireNonNull(rulesText);
        this.noticeText = Objects.requireNonNull(noticeText);
        this.coverUrl = coverUrl == null ? null : new ExternalUrl(coverUrl).value();
        this.rules = Objects.requireNonNull(rules);
        this.startsAt = Objects.requireNonNull(startsAt);
        this.scheduledEndsAt = Objects.requireNonNull(scheduledEndsAt);
        if (title.isBlank() || !startsAt.isBefore(scheduledEndsAt)) {
            throw new IllegalArgumentException("场次须有标题且截止晚于开始时间");
        }
        this.effectiveEndsAt = scheduledEndsAt;
        this.status = AuctionStatus.ACTIVE;
    }

    /** 发布具备完整规则的场次，实际开始时刻仍由出价时间窗控制。 */
    public static AuctionSession publish(String title, String description, String rulesText, String noticeText,
            @Nullable ExternalUrl cover, AuctionRules rules, Instant startsAt, Instant endsAt) {
        return new AuctionSession(UUID.randomUUID(), title, description, rulesText, noticeText,
                cover == null ? null : cover.value(), rules, startsAt, endsAt);
    }

    /** 时间窗或状态拒绝出价的原因，窗口开放时返回空。 */
    public @Nullable String closedReason(Instant now) {
        if (!now.isBefore(effectiveEndsAt) || status == AuctionStatus.SETTLED || status == AuctionStatus.CANCELLED) {
            return "场次已截止或已关闭";
        }
        if (status != AuctionStatus.ACTIVE || now.isBefore(startsAt)) {
            return "场次尚未开始";
        }
        return null;
    }

    /** @throws ConflictException 场次已结束或已取消
     * @throws BusinessException 场次尚未开始
     */
    public void requireOpen(Instant now) {
        String reason = closedReason(now);
        if (reason != null) {
            if (status == AuctionStatus.ACTIVE && now.isBefore(startsAt)
                    || status == AuctionStatus.SCHEDULED && now.isBefore(effectiveEndsAt)) {
                throw new BusinessException(reason);
            }
            throw new ConflictException(reason);
        }
    }

    /** 已达可表示的最高加价区间时返回空，防止最高价加步长溢出为负数。 */
    public @Nullable Long minNextBidAmount() {
        if (highestBidAmount == null) {
            return rules.startingPrice();
        }
        if (highestBidAmount > Long.MAX_VALUE - rules.minBidIncrement()) {
            return null;
        }
        return highestBidAmount + rules.minBidIncrement();
    }

    /**
     * 接受符合价格下限的出价；领先者也可按相同步长继续加价。返回本次实际延长的秒数。
     * @throws BusinessException 尚未开始或出价低于下限
     * @throws ConflictException 场次已结束或已取消
     */
    public int acceptBid(UUID userId, long amount, Instant now) {
        requireOpen(now);
        Long minimum = minNextBidAmount();
        if (minimum == null || amount < minimum) {
            throw new BusinessException("出价须达到当前最低可出价");
        }
        // 直接比较时刻以保留亚秒精度；最后一步只用剩余预算，避免跨越延时上限。
        int extension = now.isBefore(effectiveEndsAt.minusSeconds(rules.antiSnipingWindowSeconds())) ? 0
                : Math.min(rules.extensionStepSeconds(), rules.maxTotalExtensionSeconds() - totalExtendedSeconds);
        highestBidAmount = amount;
        highestBidder = new BidderId(userId);
        bidCount = Math.incrementExact(bidCount);
        effectiveEndsAt = effectiveEndsAt.plusSeconds(extension);
        totalExtendedSeconds += extension;
        return extension;
    }

    /** 仅到期且仍待结算的场次进入终态；返回 false 表示调用方无资金操作。 */
    public boolean settleIfDue(Instant now) {
        if (status != AuctionStatus.ACTIVE || now.isBefore(effectiveEndsAt)) {
            return false;
        }
        status = AuctionStatus.SETTLED;
        settledAt = now;
        return true;
    }

    /** 返回场次稳定标识。 */
    public UUID id() { return id; }
    /** 返回面向会员的完整拍品说明。 */
    public String itemDescription() { return itemDescription; }
    /** 返回发布时的竞价规则文案。 */
    public String rulesText() { return rulesText; }
    /** 返回参与者须知。 */
    public String noticeText() { return noticeText; }
    /** 返回本场不可变的结算与加价规则。 */
    public AuctionRules rules() { return rules; }
    /** 返回已计入有效延时的截止点。 */
    public Instant effectiveEndsAt() { return effectiveEndsAt; }
    /** 返回首次有效出价前的原定截止点。 */
    public Instant scheduledEndsAt() { return scheduledEndsAt; }
    /** 返回该场已用延时预算。 */
    public int totalExtendedSeconds() { return totalExtendedSeconds; }
    /** 返回最高出价人，用于逐人结算；零出价时为空。 */
    public @Nullable UUID highestBidderUserId() { return highestBidder == null ? null : highestBidder.value(); }
}
