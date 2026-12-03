package com.studentunion.auction.application.admin.view;

import java.time.Instant;
import java.util.UUID;

/** 已结算场次实际发放的资格，每场至多一笔。 */
public record AuctionQualificationEntry(UUID id, UUID auctionId, UUID userId, String qualificationCode,
        String qualificationName, Instant grantedAt) {}
