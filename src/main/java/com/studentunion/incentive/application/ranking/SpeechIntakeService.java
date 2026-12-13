package com.studentunion.incentive.application.ranking;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.TelegramMemberLookup;
import com.studentunion.incentive.api.SpeechCounterSample;
import com.studentunion.incentive.api.SpeechIntake;
import com.studentunion.incentive.api.SpeechSyncResult;
import com.studentunion.incentive.domain.SpeechObservation;
import com.studentunion.incentive.infrastructure.ranking.SpeechCounterWriter;
import com.studentunion.incentive.infrastructure.ranking.SpeechRankingStore;
import com.studentunion.shared.error.ConflictException;

/** 采集方和日结以日期锁为第一把锁，避免反向等待用户的计数行。 */
@Service
class SpeechIntakeService implements SpeechIntake {
    private final SpeechRankingStore store;
    private final SpeechCounterWriter counters;
    private final TelegramMemberLookup members;
    private final Clock clock;

    SpeechIntakeService(SpeechRankingStore store, SpeechCounterWriter counters,
            TelegramMemberLookup members, Clock clock) {
        this.store = store;
        this.counters = counters;
        this.members = members;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForCollection(LocalDate date) {
        store.lockForSync(date);
        if (store.isClosed(date)) {
            throw new ConflictException("发言统计日已结算");
        }
    }

    @Override
    @Transactional
    public SpeechSyncResult syncSpeechSample(long telegramUserId, LocalDate statDate, int messageCount,
            Instant sampledAt) {
        var observation = new SpeechObservation(statDate, messageCount, sampledAt);
        observation.validate(clock.instant());
        store.lockForSync(statDate);
        if (store.isClosed(statDate)) {
            return SpeechSyncResult.CLOSED;
        }
        counters.lockSource(statDate, telegramUserId);
        UUID user = members.activeMemberId(telegramUserId).orElse(null);
        return counters.sync(user, telegramUserId, observation);
    }

    /** 以整页为单位复核绑定。公开端口自身也核对日期锁和关账状态，防止收尾逻辑改写历史。 */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Set<Long> syncSettlementPage(LocalDate date, List<SpeechCounterSample> samples) {
        if (samples.isEmpty()) {
            return Set.of();
        }
        store.lockDay(date);
        if (store.isClosed(date)) {
            return Set.of();
        }
        Instant now = clock.instant();
        for (SpeechCounterSample sample : samples) {
            new SpeechObservation(date, sample.messageCount(), sample.sampledAt()).validate(now);
        }
        Map<Long, UUID> owners = members.lockActiveMemberIds(
                samples.stream().map(SpeechCounterSample::telegramUserId).toList());
        return counters.reconcile(date, samples, owners);
    }
}
