package com.studentunion.auction.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.auction.AuctionActivatedEvent;
import com.studentunion.auction.AuctionSettledEvent;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.EventfulAggregate;

/** 场次是串行化出价与结算的聚合根；时间区间左闭右开，所有判断使用取得行锁后的时刻。 */
@Table("auction_session")
public final class AuctionSession extends EventfulAggregate {
    @Id
    private final UUID id;
    private String title;
    private String itemDescription;
    private String rulesText;
    private String noticeText;
    private @Nullable String coverUrl;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private AuctionRules rules;
    private Instant startsAt;
    private Instant scheduledEndsAt;
    private Instant effectiveEndsAt;
    private int totalExtendedSeconds;
    private AuctionStatus status;
    private @Nullable Long highestBidAmount;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_NULL)
    private @Nullable BidderId highestBidder;
    private int bidCount;
    private @Nullable Instant settledAt;

    @PersistenceCreator
    private AuctionSession(UUID id, String title, String itemDescription, String rulesText, String noticeText,
            @Nullable String coverUrl, AuctionRules rules, Instant startsAt, Instant scheduledEndsAt) {
        this(id, new AuctionConfiguration(title, itemDescription, rulesText, noticeText,
                coverUrl == null ? null : new PublicMediaUrl(coverUrl), Objects.requireNonNull(rules),
                startsAt, scheduledEndsAt));
    }

    private AuctionSession(UUID id, AuctionConfiguration config) {
        this.id = Objects.requireNonNull(id);
        configure(config, AuctionRules.DEFAULTS);
        this.status = AuctionStatus.ACTIVE;
    }

    /** 发布具备完整规则的场次，实际开始时刻仍由出价时间窗控制。 */
    public static AuctionSession publish(AuctionConfiguration config) {
        return new AuctionSession(UUID.randomUUID(), config);
    }

    /** 创建待上架场次；即使已到开始时间也须显式激活后才能接受出价。 */
    public static AuctionSession schedule(AuctionConfiguration config) {
        AuctionSession session = publish(config);
        session.status = AuctionStatus.SCHEDULED;
        return session;
    }

    /**
     * 修改待上架场次或尚未开始且无人出价的已上架场次，原定与实际截止时间同步更新。
     * @throws ConflictException 场次已开拍、已关闭或已有出价承诺
     */
    public void reviseBeforeBids(AuctionConfiguration config, Instant now) {
        if (bidCount != 0 || !(status == AuctionStatus.SCHEDULED
                || status == AuctionStatus.ACTIVE && now.isBefore(this.startsAt))) {
            throw new ConflictException("只有待上架或未开始且无人出价的场次可编辑");
        }
        configure(config, rules);
    }

    /**
     * 上架后按场次时间窗开放出价。
     * @throws ConflictException 场次已过原定截止点或并非待上架状态
     */
    public void activate(Instant now) {
        if (status != AuctionStatus.SCHEDULED || !now.isBefore(scheduledEndsAt)) {
            throw new ConflictException("只有尚未到期的待上架场次可激活");
        }
        status = AuctionStatus.ACTIVE;
        registerEvent(
                new AuctionActivatedEvent(UUID.randomUUID(), id, title, rules.startingPrice(), effectiveEndsAt, now));
    }

    /**
     * 关闭出价并保留历史最高价与出价人。资金释放由持有同一场次锁的用例完成。
     * @throws ConflictException 已结算或已取消
     */
    public void cancel() {
        if (status != AuctionStatus.SCHEDULED && status != AuctionStatus.ACTIVE) {
            throw new ConflictException("已关闭的场次不能取消");
        }
        status = AuctionStatus.CANCELLED;
    }

    /**
     * 仅允许删除待上架或已取消的零出价场次，应用层还须核对实际明细。
     * @throws ConflictException 场次状态或历史出价次数不满足删除条件
     */
    public void requireDeletable() {
        if (status != AuctionStatus.SCHEDULED && status != AuctionStatus.CANCELLED) {
            throw new ConflictException("仅可删除待上架或已取消的场次");
        }
        if (bidCount != 0) {
            throw new ConflictException("场次已有出价记录，无法删除");
        }
    }

    /** 返回用于运营列表及删除审计的场次标题。 */
    public String title() { return title; }

    /** 生命周期状态与按时间判断的出价窗口分别保存。 */
    public AuctionStatus status() { return status; }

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
        int extension = now.isBefore(effectiveEndsAt.minusSeconds(rules.antiSnipingWindowSeconds()))
                ? 0
                : Math.min(rules.extensionStepSeconds(), rules.maxTotalExtensionSeconds() - totalExtendedSeconds);
        highestBidAmount = amount;
        highestBidder = new BidderId(userId);
        bidCount = Math.incrementExact(bidCount);
        effectiveEndsAt = effectiveEndsAt.plusSeconds(extension);
        totalExtendedSeconds += extension;
        return extension;
    }

    /**
     * 返回本场退款总额是否需要按真实持仓复核。在接受新价后，参与人数至多为出价次数，
     * 每笔持仓至多为当前最高价。用除法检查这个保守上界，避免乘法溢出。
     */
    public boolean needsHoldTotalCheck() {
        return highestBidAmount != null && bidCount > 0 && highestBidAmount > Long.MAX_VALUE / bidCount;
    }

    /** 仅到期且仍待结算的场次进入终态；返回 false 表示调用方无资金操作。 */
    public boolean settleIfDue(Instant now) {
        if (status != AuctionStatus.ACTIVE || now.isBefore(effectiveEndsAt)) {
            return false;
        }
        status = AuctionStatus.SETTLED;
        settledAt = now;
        registerEvent(new AuctionSettledEvent(UUID.randomUUID(), id, title, highestBidderUserId(),
                winningAmount(), now));
        return true;
    }

    /** 实际交割应核销的最高出价，空场为零。 */
    public long winningAmount() {
        return Objects.requireNonNullElse(highestBidAmount, 0L);
    }

    /** 返回场次稳定标识。 */
    public UUID id() { return id; }
    /** 返回面向会员的完整拍品说明。 */
    public String itemDescription() { return itemDescription; }
    /** 返回发布时的竞价规则文案。 */
    public String rulesText() { return rulesText; }
    /** 返回参与者须知。 */
    public String noticeText() { return noticeText; }
    /** 返回本场现行的结算与加价规则。 */
    public AuctionRules rules() { return rules; }
    /** 返回已计入有效延时的截止点。 */
    public Instant effectiveEndsAt() { return effectiveEndsAt; }
    /** 返回首次有效出价前的原定截止点。 */
    public Instant scheduledEndsAt() { return scheduledEndsAt; }
    /** 返回该场已用延时预算。 */
    public int totalExtendedSeconds() { return totalExtendedSeconds; }
    /** 返回最高出价人，用于逐人结算；零出价时为空。 */
    public @Nullable UUID highestBidderUserId() {
        return highestBidder == null ? null : highestBidder.value();
    }

    private void configure(AuctionConfiguration config, AuctionRules fallbackRules) {
        if (config.title().isBlank() || !config.startsAt().isBefore(config.scheduledEndsAt())) {
            throw new IllegalArgumentException("场次须有标题且截止晚于开始时间");
        }
        Objects.requireNonNull(config.itemDescription());
        Objects.requireNonNull(config.rulesText());
        Objects.requireNonNull(config.noticeText());
        title = config.title();
        itemDescription = config.itemDescription();
        rulesText = config.rulesText();
        noticeText = config.noticeText();
        coverUrl = config.coverUrl() == null ? null : config.coverUrl().value();
        rules = Objects.requireNonNullElse(config.rules(), fallbackRules);
        startsAt = config.startsAt();
        scheduledEndsAt = config.scheduledEndsAt();
        effectiveEndsAt = scheduledEndsAt;
    }
}
