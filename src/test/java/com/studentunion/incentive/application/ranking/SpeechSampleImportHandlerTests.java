package com.studentunion.incentive.application.ranking;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.studentunion.identity.TelegramMemberLookup;
import com.studentunion.incentive.domain.SpeechObservation;
import com.studentunion.incentive.infrastructure.ranking.MemberSpeechSample;
import com.studentunion.incentive.infrastructure.ranking.SpeechBatchWriter;
import com.studentunion.incentive.infrastructure.ranking.SpeechRankingStore;
import com.studentunion.shared.transfer.ImportRejection;
import com.studentunion.shared.transfer.ImportRow;
import com.studentunion.shared.transfer.ImportWriteStrategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@DisplayName("发言导入的整批资格校验与幂等压缩")
class SpeechSampleImportHandlerTests {
    @ParameterizedTest
    @EnumSource(ImportWriteStrategy.class)
    @DisplayName("同一微秒保留首个累计值，未来采样逐行拒绝，两种策略收到相同的有效快照")
    void keepsFirstEqualTimestamp(ImportWriteStrategy strategy) {
        UUID owner = UUID.randomUUID();
        LocalDate day = LocalDate.parse("2026-01-01");
        var members = mock(TelegramMemberLookup.class);
        var ranking = mock(SpeechRankingStore.class);
        var writer = mock(SpeechBatchWriter.class);
        when(members.activeMemberIds(List.of(1L))).thenReturn(Map.of(1L, owner));
        when(ranking.lockAndFindClosed(List.of(day))).thenReturn(Set.of());
        var handler = new SpeechSampleImportHandler(members, ranking, writer,
                Clock.fixed(Instant.parse("2026-01-02T00:00:00Z"), ZoneOffset.UTC));
        ImportRow future = row(4, "9", "2026-01-03T12:00:00Z");
        List<ImportRow> batch = List.of(row(2, "3", "2026-01-01T12:00:00.00000011Z"),
                row(3, "4", "2026-01-01T12:00:00.00000013Z"), future);

        List<ImportRejection> errors = handler.write(batch, strategy);

        assertThat(errors).singleElement().satisfies(error -> assertThat(error.row()).isEqualTo(future));
        verify(writer).write(List.of(new MemberSpeechSample(owner,
                new SpeechObservation(day, 3, Instant.parse("2026-01-01T12:00:00Z")))), strategy);
    }

    private static ImportRow row(int number, String count, String at) {
        return new ImportRow(1, number, List.of("1", "2026-01-01", count, at));
    }
}
