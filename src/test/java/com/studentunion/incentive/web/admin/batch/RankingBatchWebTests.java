package com.studentunion.incentive.web.admin.batch;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.studentunion.incentive.application.ranking.RankingAdminService;
import com.studentunion.shared.batch.testsupport.AdminBatchWebFixture;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RankingBatchController.class)
@DisplayName("UTC 日榜补结的批次顺序与数量上限")
class RankingBatchWebTests extends AdminBatchWebFixture {
    private static final String PATH = "incentives/rankings/batch-settle";
    @MockitoBean RankingAdminService rankings;

    @Test
    @DisplayName("逆序提交的日期按升序调用单日用例并返回对应日期的回执")
    void executesInAscendingOrder() throws Exception {
        submit(POST, PATH, """
                {"statDates":["2026-01-03","2026-01-01"]}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value("2026-01-01"))
                .andExpect(jsonPath("$.items[1].id").value("2026-01-03"));

        InOrder ordered = inOrder(rankings);
        ordered.verify(rankings).settle(LocalDate.parse("2026-01-01"));
        ordered.verify(rankings).settle(LocalDate.parse("2026-01-03"));
    }

    @Test
    @DisplayName("三十二个不同的日期在日结事务前整批拒绝")
    void rejectsTooManyDays() throws Exception {
        List<LocalDate> dates = IntStream.range(0, 32).mapToObj(LocalDate.of(2026, 1, 1)::plusDays).toList();
        String body = json.writeValueAsString(json.createObjectNode().set("statDates", json.valueToTree(dates)));

        submit(POST, PATH, body).andExpect(status().isBadRequest());

        verifyNoInteractions(rankings, transactions);
    }

    @Test
    @DisplayName("相同日期重复时不触发补结")
    void rejectsDuplicateDates() throws Exception {
        submit(POST, PATH, """
                {"statDates":["2026-01-01","2026-01-02","2026-01-01"]}
                """).andExpect(status().isBadRequest());
        verifyNoInteractions(rankings, transactions);
    }
}
