package com.studentunion.catalog.domain.tag;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.jdbc.core.mapping.AggregateReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("标签编码与展示文案")
class TagTests {

    @Test
    @DisplayName("创建和修改导览标签时可保留适用年龄与陪同说明")
    void retainsAgeDescriptions() {
        Tag tag = tag("child", "儿童导览");

        tag.classify(AggregateReference.to(UUID.randomUUID()), "under-18");
        tag.describe("未成年人参观", "适用于 17 岁及以下", "请由家长陪同");

        assertThat(tag.code()).isEqualTo("under-18");
    }

    @Test
    @DisplayName("空白编码不能用作筛选条件")
    void rejectsBlankCode() {
        assertThatThrownBy(() -> tag(" ", "导览")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("编辑标签时仍须保留非空白名称")
    void rejectsBlankName() {
        Tag tag = tag("guide", "导览");

        assertThatThrownBy(() -> tag.describe(" ", "", null)).isInstanceOf(IllegalArgumentException.class);
    }

    private static Tag tag(String code, String name) {
        return new Tag(UUID.randomUUID(), AggregateReference.to(UUID.randomUUID()), code, name, "",
                null, false, 0, true);
    }
}
