package com.studentunion.auction.application;

import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;

/** 竞拍操作的历史审计编码。每个动作绑定其目标类型，供写入和台账筛选共用。 */
public final class AuctionAudit {
    public static final String MODULE = "auction";

    public static final AuditTarget AUCTION = new AuditTarget(MODULE, "AUCTION");
    public static final AuditAction AUCTION_CREATED = AUCTION.action("AUCTION_CREATED");
    public static final AuditAction AUCTION_UPDATED = AUCTION.action("AUCTION_UPDATED");
    public static final AuditAction AUCTION_ACTIVATED = AUCTION.action("AUCTION_ACTIVATED");
    public static final AuditAction AUCTION_CANCELLED = AUCTION.action("AUCTION_CANCELLED");
    public static final AuditAction AUCTION_SETTLED = AUCTION.action("AUCTION_SETTLED");
    public static final AuditAction AUCTION_DELETED = AUCTION.action("AUCTION_DELETED");

    private AuctionAudit() {}
}
