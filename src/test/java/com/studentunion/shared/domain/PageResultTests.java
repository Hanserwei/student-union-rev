package com.studentunion.shared.domain;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

@DisplayName("分页结果不变式与派生属性")
class PageResultTests {

    @Test
    @DisplayName("分页结果持有不可变的当前页快照")
    void copiesItems() {
        List<String> items = new ArrayList<>(List.of("first"));
        PageResult<String> result = new PageResult<>(items, PageQuery.of(0, 2), 1);

        items.clear();

        assertThat(result.items()).containsExactly("first");
        assertThat(result.isEmpty()).isFalse();
        assertThatExceptionOfType(UnsupportedOperationException.class).isThrownBy(() -> result.items().clear());
    }

    @Test
    @DisplayName("没有匹配记录时总页数为零且不存在下一页")
    void representsEmptyResult() {
        PageResult<String> result = new PageResult<>(List.of(), PageQuery.of(0), 0);

        assertThat(result.isEmpty()).isTrue();
        assertThat(result.totalPages()).isZero();
        assertThat(result.hasNext()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "0, 20, 0",
            "1, 20, 1",
            "20, 20, 1",
            "21, 20, 2",
            "9223372036854775807, 100, 92233720368547759",
            "9223372036854775807, 1, 9223372036854775807"
    })
    @DisplayName("总页数向上取整且在 long 边界不会溢出")
    void calculatesTotalPages(long totalElements, int size, long pages) {
        PageResult<String> result = new PageResult<>(List.of(), PageQuery.of(0, size), totalElements);

        assertThat(result.totalPages()).isEqualTo(pages);
    }

    @ParameterizedTest
    @CsvSource({"0, 20, 21, true", "1, 20, 21, false", "0, 20, 20, false", "2, 20, 1, false"})
    @DisplayName("下一页依据当前页码与总记录数计算")
    void checksNextPage(int page, int size, long totalElements, boolean hasNext) {
        PageResult<String> result = new PageResult<>(List.of(), PageQuery.of(page, size), totalElements);

        assertThat(result.hasNext()).isEqualTo(hasNext);
    }

    @Test
    @DisplayName("拒绝负数总记录数")
    void rejectsNegativeTotal() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new PageResult<>(List.of(), PageQuery.of(0), -1));
    }

    @Test
    @DisplayName("拒绝当前页记录数超过页长")
    void rejectsOversizedPage() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new PageResult<>(List.of("first", "second"), PageQuery.of(0, 1), 10));
    }

    @Test
    @DisplayName("拒绝当前页记录数超过总记录数")
    void rejectsInconsistentTotal() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new PageResult<>(List.of("first", "second"), PageQuery.of(0, 2), 1));
    }

    @Test
    @DisplayName("分页条件不能为空")
    void requiresQuery() {
        assertThatNullPointerException().isThrownBy(() -> new PageResult<>(List.of(), null, 0))
                .withMessage("Page query must not be null");
    }
}
