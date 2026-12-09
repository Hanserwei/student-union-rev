package com.studentunion.catalog.domain.tag;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jdbc.core.mapping.AggregateReference;

import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("标签的成年语义守卫")
class AdultTagPolicyTests {
    @ParameterizedTest
    @ValueSource(strings = {"未成年", "17岁", "十七岁", "１６歲", "under-18", "aged 15", "17-year-old", "minors"})
    @DisplayName("编码、名称、描述任一包含低龄表述时拒绝写入")
    void rejectsUnderage(String text) {
        assertThatThrownBy(() -> tag(text, "导览", "")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> tag("guide", text, "")).isInstanceOf(BusinessException.class);
        Tag tag = tag("guide", "导览", "");
        assertThatThrownBy(() -> tag.describe("导览", text, null)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("十八岁及以上的资料可使用成年年龄描述")
    void acceptsAdults() {
        assertThatCode(() -> tag("18plus", "十八岁及以上", "25岁")).doesNotThrowAnyException();
    }

    private Tag tag(String code, String name, String description) {
        return new Tag(UUID.randomUUID(), AggregateReference.to(UUID.randomUUID()), code, name, description,
                null, false, 0, true);
    }
}
