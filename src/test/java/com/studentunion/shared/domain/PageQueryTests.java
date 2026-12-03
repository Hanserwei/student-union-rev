package com.studentunion.shared.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("分页查询约束")
class PageQueryTests {

    @Test
    @DisplayName("未指定页长时使用默认页长")
    void usesDefaultSize() {
        PageQuery query = PageQuery.of(2);

        assertThat(query.size()).isEqualTo(PageQuery.DEFAULT_SIZE).isEqualTo(20);
        assertThat(query.offset()).isEqualTo(40);
    }

    @ParameterizedTest
    @CsvSource({"0, 1, 0", "0, 100, 0", "2, 20, 40", "100, 100, 10000", "10000, 1, 10000"})
    @DisplayName("按零基页码计算偏移并接受包含上限的合法边界")
    void calculatesValidOffset(int page, int size, long offset) {
        PageQuery query = PageQuery.of(page, size);

        assertThat(query.offset()).isEqualTo(offset);
    }

    @ParameterizedTest
    @CsvSource({"-1, 20", "0, 0", "0, 101", "101, 100", "10001, 1", "2147483647, 100"})
    @DisplayName("拒绝非法页码、页长、深分页及可能导致整型溢出的输入")
    void rejectsInvalidQuery(int page, int size) {
        assertThatIllegalArgumentException().isThrownBy(() -> PageQuery.of(page, size));
    }
}
