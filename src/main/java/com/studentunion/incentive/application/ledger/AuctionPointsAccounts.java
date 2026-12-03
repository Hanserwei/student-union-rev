package com.studentunion.incentive.application.ledger;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.incentive.PointsStanding;
import com.studentunion.incentive.domain.account.IncentiveAccount;
import com.studentunion.incentive.domain.account.IncentiveAccountRepository;
import com.studentunion.incentive.domain.account.PointsEntryType;
import com.studentunion.incentive.domain.account.PostingReference;

/** 竞拍资金适配器沿用场次事务，使出价与差额冻结、结算与逐人返还分别原子提交。 */
@Service
@Transactional
class AuctionPointsAccounts implements PointsAccountPort {
    private final AccountLedger ledger;
    private final IncentiveAccountRepository accounts;
    private final Clock clock;

    AuctionPointsAccounts(AccountLedger ledger, IncentiveAccountRepository accounts, Clock clock) {
        this.ledger = ledger;
        this.accounts = accounts;
        this.clock = clock;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public PointsStanding getStanding(UUID userId) {
        return accounts.findById(userId).map(IncentiveAccount::standing)
                .orElseGet(() -> new PointsStanding(userId, 0, 0, 0));
    }

    /** {@inheritDoc} */
    @Override
    public void freezeForAuction(UUID userId, UUID auctionId, UUID bidId, long amount, String idempotencyKey) {
        post(userId, auctionId, amount, idempotencyKey, PointsEntryType.AUCTION_FREEZE);
    }

    /** {@inheritDoc} */
    @Override
    public void refundAuctionFreeze(UUID userId, UUID auctionId, UUID bidId, long amount, String idempotencyKey) {
        post(userId, auctionId, amount, idempotencyKey, PointsEntryType.AUCTION_REFUND);
    }

    /** {@inheritDoc} */
    @Override
    public void settleAuctionWin(UUID userId, UUID auctionId, UUID bidId, long amount, String idempotencyKey) {
        post(userId, auctionId, amount, idempotencyKey, PointsEntryType.AUCTION_SETTLE_DEDUCT);
    }

    private void post(UUID userId, UUID auctionId, long amount, String key, PointsEntryType type) {
        ledger.postAuction(userId, type, amount, new PostingReference(key, auctionId, clock.instant()));
    }
}
