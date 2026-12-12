package com.studentunion.telegrambot.speech;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.api.SpeechDaySource;
import com.studentunion.incentive.api.SpeechIntake;
import com.studentunion.incentive.api.SpeechSyncResult;
import com.studentunion.telegrambot.state.BotSpeechCounter;
import com.studentunion.telegrambot.state.BotSpeechCounterStore;

/** 持久计数的收尾不随接收开关停用，关停或重启前的未同步日期仍可完成结算。 */
@Component
class SpeechDayFinalizer implements SpeechDaySource {
    private final SpeechIntake intake;
    private final BotSpeechCounterStore counters;

    SpeechDayFinalizer(SpeechIntake intake, BotSpeechCounterStore counters) {
        this.intake = intake;
        this.counters = counters;
    }

    @Override
    public Set<LocalDate> outstandingBefore(LocalDate today) {
        return counters.openDays(today);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void finish(LocalDate day, boolean closed) {
        if (!closed) {
            long after = 0;
            List<BotSpeechCounter> page;
            do {
                page = counters.pendingDay(day, after, 500);
                for (BotSpeechCounter snapshot : page) {
                    apply(intake, counters, snapshot);
                    after = snapshot.telegramUserId();
                }
            } while (page.size() == 500);
        }
        counters.finishDay(day);
    }

    /** 未绑定和跨来源旧采样留到最终结算复核，归档时不伪造确认数。 */
    static void apply(SpeechIntake intake, BotSpeechCounterStore counters, BotSpeechCounter snapshot) {
        SpeechSyncResult result = intake.syncSpeechSample(snapshot.telegramUserId(), snapshot.statDate(),
                snapshot.messageCount(), snapshot.lastMessageAt());
        if (result == SpeechSyncResult.APPLIED || result == SpeechSyncResult.COVERED) {
            counters.markSynced(snapshot);
        }
    }
}
