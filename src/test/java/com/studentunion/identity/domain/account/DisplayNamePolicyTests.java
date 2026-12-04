package com.studentunion.identity.domain.account;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("公开昵称的 Unicode 输入边界")
class DisplayNamePolicyTests {

    @Test
    @DisplayName("补充平面的 emoji 按码点计长，允许恰好 32 个")
    void countsCodePoints() {
        String name = "🌙".repeat(32);
        assertThat(DisplayNamePolicy.requireValid(name)).isEqualTo(name);
        assertThatThrownBy(() -> DisplayNamePolicy.requireValid(name + "🌙")).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("首尾全角和不换行空格移除，保留内部空格及 emoji 连写")
    void preservesJoinedEmoji() {
        assertThat(DisplayNamePolicy.requireValid("　骑行　小队 🚴‍♀️ ")).isEqualTo("骑行　小队 🚴‍♀️");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"　  ", "\u200D\uFE0F", "含\u202E字", "\u2067右", "跨\u2028行", "末尾\n", "\t前缀", "无\u0000效", "\uD83D!"})
    @DisplayName("缺值、纯不可见、控制符和无效 UTF-16 均拒绝")
    void rejectsHiddenText(String input) {
        assertThatThrownBy(() -> DisplayNamePolicy.requireValid(input)).isInstanceOf(BusinessException.class);
    }
}
