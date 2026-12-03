package com.studentunion.content.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("CommonMark 正文与 HTTPS 导航")
class EditorialTextTests {

    @ParameterizedTest
    @ValueSource(strings = {
            "[帮助](https://example.org/help)",
            "![封面](https://example.org/cover.png)",
            "[帮助][手册]\n\n[手册]: https://example.org/help",
            "<https://example.org/help>",
            "[1] 中 a < b",
            "代码示例：`<b>`"
    })
    @DisplayName("安全链接、引用、自动链接、图片及普通文字保留原始排版")
    void preservesSafeMarkdown(String source) {
        assertThat(EditorialText.body(source)).isEqualTo(source);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[入口](http://example.org/help)",
            "![](data:example)",
            "[入口][手册]\n\n[手册]: javascript:example",
            "[未用引用]: http://example.org/help",
            "<http://example.org/help>",
            "[相对导航](/help)",
            "正文 <strong>强调</strong>",
            "<div>段落</div>"
    })
    @DisplayName("内联及引用目标均须是 HTTPS，原生 HTML 在编辑时拒绝")
    void rejectsUnsafeNodes(String source) {
        assertThatIllegalArgumentException().isThrownBy(() -> EditorialText.body(source));
    }
}
