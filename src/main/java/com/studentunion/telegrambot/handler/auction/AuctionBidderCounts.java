package com.studentunion.telegrambot.handler.auction;

import java.util.List;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import com.studentunion.auction.api.AuctionBrief;
import com.studentunion.auction.api.AuctionDetailSnapshot;
import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.shared.audit.AdminAuditFilter;
import com.studentunion.shared.audit.AdminAuditQueryService;
import com.studentunion.shared.audit.AdminAuditRecord;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;
import com.studentunion.shared.domain.PageQuery;

/** 出价笔数包含同一人的追加出价。每名会员在一场竞拍中仅有一份担保持仓，取消时逐人全额退回。 */
@Component
final class AuctionBidderCounts {
    private static final AuditAction CANCELLED = new AuditTarget("auction", "AUCTION").action("AUCTION_CANCELLED");
    private static final String UNAVAILABLE = "历史人数未提供";

    private final AuctionOpsPort auctions;
    private final AdminAuditQueryService audit;

    AuctionBidderCounts(AuctionOpsPort auctions, AdminAuditQueryService audit) {
        this.auctions = auctions;
        this.audit = audit;
    }

    /** 单笔和空场可直接得出人数。已交割场次的冻结均已释放，运营端口未提供历史去重数。 */
    String describe(AuctionBrief auction) {
        if (auction.bidCount() <= 1) {
            return Integer.toString(auction.bidCount());
        }
        return switch (auction.status()) {
            case "ACTIVE" -> {
                AuctionDetailSnapshot current = auctions.auctionDetail(auction.auctionId());
                yield current.version() == auction.version() ? Long.toString(current.heldCount()) : "已变化，请刷新";
            }
            case "CANCELLED" -> refundedCount(auction);
            default -> UNAVAILABLE;
        };
    }

    /** 只提取同场次、同版本取消审计的退款人数，历史缺项时不推算，审计主体和原因不得进入卡片。 */
    private String refundedCount(AuctionBrief auction) {
        var filter = new AdminAuditFilter(null, CANCELLED.target().module(), CANCELLED.code(),
                CANCELLED.target().type(), auction.auctionId().toString(), null, null, null);
        List<AdminAuditRecord> records = audit.search(filter, PageQuery.of(0, 1)).items();
        if (records.isEmpty()) {
            return UNAVAILABLE;
        }
        JsonNode detail = records.getFirst().detailJson();
        long count = detail.path("refundedCount").longValue(-1);
        if (detail.path("version").longValue(-1) != auction.version() || count <= 0 || count > auction.bidCount()) {
            return UNAVAILABLE;
        }
        return Long.toString(count);
    }
}
