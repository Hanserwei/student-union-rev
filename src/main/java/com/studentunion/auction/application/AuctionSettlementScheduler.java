package com.studentunion.auction.application;

import java.time.Clock;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.studentunion.auction.infrastructure.AuctionParticipation;

/** 运维显式启用后扫描到期场次，每场均由独立事务处理。 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.auction.settlement.scheduler-enabled", havingValue = "true")
class AuctionSettlementScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(AuctionSettlementScheduler.class);
    private final AuctionParticipation participants;
    private final AuctionSettlementService settlement;
    private final Clock clock;

    AuctionSettlementScheduler(AuctionParticipation participants, AuctionSettlementService settlement, Clock clock) {
        this.participants = participants;
        this.settlement = settlement;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.auction.settlement.scan-delay:PT30S}")
    void scan() {
        for (UUID id : participants.due(clock.instant())) {
            try {
                settlement.settle(id);
            } catch (RuntimeException failure) {
                LOG.error("场次 {} 结算失败，下轮重试", id, failure);
            }
        }
    }
}
