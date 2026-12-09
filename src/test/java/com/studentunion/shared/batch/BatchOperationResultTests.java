package com.studentunion.shared.batch;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("批量回执计数与快照")
class BatchOperationResultTests {
    @ParameterizedTest
    @CsvSource({"1,1,1", "2,1,1", "1,-1,2", "1,2,-1"})
    @DisplayName("计数为负、合计不符或与明细长度不符时拒绝构造")
    void inconsistentCounts(int total, int succeeded, int failed) {
        List<BatchItemResult> items = List.of(BatchItemResult.succeeded("a", null));

        assertThatThrownBy(() -> new BatchOperationResult(total, succeeded, failed, items))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("已返回的明细独立于调用方临时列表")
    void immutableSnapshot() {
        var items = new ArrayList<>(List.of(BatchItemResult.succeeded("a", null)));
        var result = new BatchOperationResult(1, 1, 0, items);

        items.clear();

        assertThat(result.items()).hasSize(1);
    }
}
