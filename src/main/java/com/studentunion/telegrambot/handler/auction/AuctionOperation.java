package com.studentunion.telegrambot.handler.auction;

import java.time.Instant;

import com.studentunion.auction.api.AuctionDetailSnapshot;

/** 详情和确认卡共用可操作条件，提交时竞拍模块仍会在场次锁内复核。 */
enum AuctionOperation {
    /** 待上架场次须早于原定截止点，可在开拍前预告。 */
    ACTIVATE("上架开拍"),
    /** 仅已上架且到达实际截止点的场次可手结，包含最后一次出价触发的延时。 */
    SETTLE("立即手结交割"),
    /** 取消未交割场次，在同一事务中退还所有参与者的冻结积分。 */
    CANCEL("紧急取消并全额退款");

    private final String label;

    AuctionOperation(String label) {
        this.label = label;
    }

    /** 实际截止点属于交割窗口，上架则必须早于原定截止点。 */
    boolean available(AuctionDetailSnapshot detail, Instant now) {
        return switch (this) {
            case ACTIVATE -> "SCHEDULED".equals(detail.status()) && now.isBefore(detail.scheduledEndsAt());
            case SETTLE -> "ACTIVE".equals(detail.status()) && !now.isBefore(detail.effectiveEndsAt());
            case CANCEL -> "SCHEDULED".equals(detail.status()) || "ACTIVE".equals(detail.status());
        };
    }

    String label() {
        return label;
    }
}
