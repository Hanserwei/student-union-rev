package com.studentunion.incentive.application.ranking;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.TelegramMemberLookup;
import com.studentunion.incentive.api.SpeechIntake;
import com.studentunion.incentive.api.SpeechSyncResult;
import com.studentunion.incentive.domain.SpeechObservation;
import com.studentunion.incentive.infrastructure.ranking.SpeechRankingStore;
import com.studentunion.shared.error.ConflictException;

/** 采集方和日结以日期锁为第一把锁，避免反向等待用户的计数行。 */
@Service
class SpeechIntakeService implements SpeechIntake {
    private final SpeechRankingStore store;
    private final TelegramMemberLookup members;
    private final Clock clock;

    SpeechIntakeService(SpeechRankingStore store, TelegramMemberLookup members, Clock clock) {
        this.store = store;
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
        UUID user = members.activeMemberId(telegramUserId).orElse(null);
        return user == null ? SpeechSyncResult.UNBOUND : store.syncCounter(user, telegramUserId, observation);
    }
}
