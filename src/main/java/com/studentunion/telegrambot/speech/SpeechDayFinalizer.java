package com.studentunion.telegrambot.speech;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.api.SpeechCounterSample;
import com.studentunion.incentive.api.SpeechDaySource;
import com.studentunion.incentive.api.SpeechIntake;
import com.studentunion.telegrambot.state.BotSpeechCounter;
import com.studentunion.telegrambot.state.BotSpeechCounterRepository;

/** 持久计数的收尾不随接收开关停用，关停或重启前的未同步日期仍可完成结算。 */
@Component
class SpeechDayFinalizer implements SpeechDaySource {
    private static final int PAGE_SIZE = 500;

    private final SpeechIntake intake;
    private final BotSpeechCounterRepository counters;

    SpeechDayFinalizer(SpeechIntake intake, BotSpeechCounterRepository counters) {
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
                page = counters.settlementPage(day, after, PAGE_SIZE);
                if (page.isEmpty()) {
                    break;
                }
                List<SpeechCounterSample> samples = page.stream()
                        .map(row -> new SpeechCounterSample(row.telegramUserId(), row.messageCount(),
                                row.lastMessageAt()))
                        .toList();
                Set<Long> accepted = intake.syncSettlementPage(day, samples);
                counters.markFinalCounts(day, accepted);
                after = page.getLast().telegramUserId();
            } while (page.size() == PAGE_SIZE);
        }
        counters.finishDay(day);
    }
}
