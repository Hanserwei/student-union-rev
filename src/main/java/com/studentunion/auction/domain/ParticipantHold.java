package com.studentunion.auction.domain;

import java.util.UUID;

/** 到期结算加载的个人冻结快照，关联本人最高出价记录以供流水追溯。 */
public record ParticipantHold(UUID userId, UUID bidId, long frozenPoints) {}
