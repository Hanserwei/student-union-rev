package com.studentunion.incentive.application.ranking;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramMemberLookup;
import com.studentunion.incentive.domain.SpeechObservation;
import com.studentunion.incentive.infrastructure.ranking.MemberSpeechSample;
import com.studentunion.incentive.infrastructure.ranking.SpeechBatchWriter;
import com.studentunion.incentive.infrastructure.ranking.SpeechRankingStore;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.transfer.ImportRejection;
import com.studentunion.shared.transfer.ImportRow;
import com.studentunion.shared.transfer.ImportWriteStrategy;
import com.studentunion.shared.transfer.LargeImportHandler;

/** 文件与可信采样端点使用同一会员映射、日期共享锁和时间判新规则。 */
@Component
class SpeechSampleImportHandler implements LargeImportHandler {
    private static final List<String> HEADERS = List.of("telegramUserId", "statDate", "messageCount", "sampledAt");
    private final TelegramMemberLookup members;
    private final SpeechRankingStore rankings;
    private final SpeechBatchWriter writer;
    private final Clock clock;

    SpeechSampleImportHandler(TelegramMemberLookup members, SpeechRankingStore rankings, SpeechBatchWriter writer,
            Clock clock) {
        this.members = members;
        this.rankings = rankings;
        this.writer = writer;
        this.clock = clock;
    }

    @Override
    public String dataset() { return "speech-samples"; }

    @Override
    public List<String> headers() { return HEADERS; }

    @Override
    public List<ImportRejection> write(List<ImportRow> rows, ImportWriteStrategy strategy) {
        List<ImportRejection> errors = new ArrayList<>();
        List<Sample> valid = new ArrayList<>(rows.size());
        Instant now = clock.instant();
        for (ImportRow row : rows) {
            try {
                valid.add(parse(row, now));
            } catch (BusinessException invalid) {
                errors.add(new ImportRejection(row, invalid.getMessage()));
            }
        }
        if (valid.isEmpty())
            return errors;
        Set<LocalDate> closed = rankings
                .lockAndFindClosed(valid.stream().map(s -> s.value().date()).distinct().toList());
        Map<Long, UUID> owners = members.activeMemberIds(valid.stream().map(Sample::telegram).distinct().toList());

        Map<Key, MemberSpeechSample> newest = new HashMap<>();
        for (Sample sample : valid) {
            UUID owner = owners.get(sample.telegram());
            if (owner == null)
                errors.add(new ImportRejection(sample.row(), "账号未绑定 Telegram 或已停用"));
            else if (closed.contains(sample.value().date()))
                errors.add(new ImportRejection(sample.row(), "统计日已结算"));
            else
                newest.merge(new Key(sample.value().date(), owner), new MemberSpeechSample(owner, sample.value()),
                        (a, b) -> a.observation().sampledAt().isBefore(b.observation().sampledAt()) ? b : a);
        }
        // 同主键只写最新值，同一微秒保留首条；所有批次按同一主键顺序加行锁，避免交错等待。
        writer.write(
                newest.values().stream().sorted(Comparator.comparing((MemberSpeechSample s) -> s.observation().date())
                        .thenComparing(s -> s.user().toString())).toList(),
                strategy);
        errors.sort(Comparator.comparingInt((ImportRejection e) -> e.row().sheet())
                .thenComparingInt(e -> e.row().number()));
        return errors;
    }

    private static Sample parse(ImportRow row, Instant now) {
        List<String> cells = row.cells();
        if (cells.size() != HEADERS.size())
            throw new BusinessException("列数与表头不一致");
        try {
            long telegram = Long.parseLong(cells.get(0));
            if (telegram <= 0)
                throw new BusinessException("Telegram 用户标识须为正整数");
            LocalDate date = LocalDate.parse(cells.get(1));
            if (date.getYear() < 1 || date.getYear() > 9999)
                throw new BusinessException("统计日须使用四位公历年份");
            int count = Integer.parseInt(cells.get(2));
            Instant at = Instant.parse(cells.get(3));
            new SpeechObservation(date, count, at).validate(now);
            // PostgreSQL 时间戳四舍五入至微秒，两种批写在比较同一主键前先对齐这个精度。
            Instant rounded = at.plusNanos(500).truncatedTo(ChronoUnit.MICROS);
            return new Sample(row, telegram, new SpeechObservation(date, count, rounded));
        } catch (NumberFormatException invalid) {
            throw new BusinessException("Telegram 用户标识或发言条数不是有效整数");
        } catch (DateTimeException invalid) {
            throw new BusinessException("统计日或采样时刻不是有效的 ISO 日期或时间");
        }
    }

    /**
     * @param row 原始位置供逐行回执使用
     * @param telegram 用于一次集合查询的有效外部标识
     * @param value 已校验且对齐数据库精度的读数
     */
    private record Sample(ImportRow row, long telegram, SpeechObservation value) {}

    /**
     * @param day 数据库组合主键的统计日
     * @param owner 同日内唯一的站内会员标识
     */
    private record Key(LocalDate day, UUID owner) {}
}
