package com.studentunion.telegrambot.handler.content;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.OptimisticLockingFailureException;

import com.studentunion.content.api.ContentItemBrief;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramText;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("管理员内容分页与版本刷新")
class ContentCommandListTests extends ContentCommandFixture {

    @ParameterizedTest
    @ValueSource(strings = {"/notices", "/announcements cd", "/entertainments", "/report_pin"})
    @DisplayName("审核员无权打开任何内容命令")
    void deniesReviewer(String input) {
        operator = REVIEWER;

        assertThatThrownBy(() -> command(input)).isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(content, reports, queries, callbacks, api);
    }

    @Test
    @DisplayName("操作员失去管理权限后，已签发按钮不能继续操作")
    void rechecksAdminAtClick() {
        when(content.listNotices(CD, FIRST)).thenReturn(page(notice(true)));
        command("/notices cd");
        operator = REVIEWER;

        assertThatThrownBy(() -> click("1 停用")).isInstanceOf(ForbiddenException.class);

        verify(content).listNotices(CD, FIRST);
        verifyNoMoreInteractions(content);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/notices cd cq", "/announcements !!!", "/entertainments CD", "/report_pin 1-2-3-4-5"})
    @DisplayName("非法参数不会扩大为全站查询")
    void rejectsInvalidInput(String input) {
        assertThatThrownBy(() -> command(input)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(content, reports, queries, callbacks, api);
    }

    @Test
    @DisplayName("通知条启用和停用分别固定目标开关与版本，保存后展示最新版本")
    void togglesNotice() {
        var enabled = new ContentItemBrief(ID, "cd", "本城通知", true, null, null, null, 9);
        when(content.listNotices(CD, FIRST)).thenReturn(page(notice(false))).thenReturn(page(enabled));
        when(content.setNoticeEnabled(ID, "cd", 8L, true)).thenReturn(SAVED);

        command("/notices cd");
        assertThat(action("1 启用").expectedVersion()).isEqualTo(8L);
        TelegramText changed = click("1 启用");

        verify(content).setNoticeEnabled(ID, "cd", 8L, true);
        assertThat(changed.text()).contains("启用成功", "已启用", "版本 9");
        assertThat(action("1 停用").expectedVersion()).isEqualTo(9L);
    }

    @Test
    @DisplayName("全站查询中的城市稿件以实际城市写入，再回到全部范围")
    void distinguishesItemCityFromFilter() {
        when(content.listNotices(null, FIRST)).thenReturn(page(notice(true)));
        when(content.setNoticeEnabled(ID, "cd", 8L, false)).thenReturn(SAVED);

        command("/notices");
        click("1 停用");

        verify(content).setNoticeEnabled(ID, "cd", 8L, false);
        verify(content, times(2)).listNotices(null, FIRST);
    }

    @Test
    @DisplayName("标题中的联系方式不会出现在消息正文和回调快照")
    void hidesPrivateTitle() {
        var item = new ContentItemBrief(ID, "cd", "请联系 @private", false, null, null, null, 8);
        when(content.listNotices(CD, FIRST)).thenReturn(page(item));

        TelegramText response = command("/notices cd");

        assertThat(response.text()).contains("已隐去").doesNotContain("@private");
        assertThat(action("1 启用").payload().toString()).doesNotContain("@private");
    }

    @Test
    @DisplayName("全站通知按空城市提交，不能把空值变为字符串")
    void preservesNullCity() {
        var item = new ContentItemBrief(ID, null, "全站通知", false, null, null, null, 8);
        when(content.listNotices(null, FIRST)).thenReturn(page(item));
        when(content.setNoticeEnabled(ID, null, 8L, true)).thenReturn(SAVED);

        command("/notices");
        click("1 启用");

        verify(content).setNoticeEnabled(ID, null, 8L, true);
    }

    @Test
    @DisplayName("第二页写入发生 409，保留城市和页码，重新签发最新版本，不重放操作")
    void refreshesSamePageOnConflict() {
        PageQuery second = PageQuery.of(1, 5);
        var newer = new ContentItemBrief(ID, "cd", "已变更的通知", false, null, null, null, 13);
        when(content.listNotices(CD, FIRST)).thenReturn(new PageResult<>(List.of(notice(true)), FIRST, 6));
        when(content.listNotices(CD, second)).thenReturn(new PageResult<>(List.of(notice(true)), second, 6))
                .thenReturn(new PageResult<>(List.of(newer), second, 6));
        when(content.setNoticeEnabled(ID, "cd", 8, false)).thenThrow(new ConflictException("版本不匹配"));

        command("/notices cd");
        click("下一页");
        TelegramText response = click("1 停用");

        assertThat(response.text()).contains("409", "刷新");
        assertThat(click("↻ 刷新").text()).contains("第 2 页", "已变更的通知", "版本 13");
        assertThat(action("1 启用").expectedVersion()).isEqualTo(13L);
        assertThat(buttons()).extracting(InlineKeyboardButton::text).contains("上一页").doesNotContain("下一页");
        verify(content).listNotices(CD, FIRST);
        verify(content, times(2)).listNotices(CD, second);
        verify(content).setNoticeEnabled(ID, "cd", 8, false);
        verifyNoMoreInteractions(content);
    }

    @Test
    @DisplayName("仓储乐观锁冲突也刷新摘要并屏蔽底层细节")
    void handlesSaveConflict() {
        when(content.listNotices(CD, FIRST)).thenReturn(page(notice(true)));
        when(content.setNoticeEnabled(ID, "cd", 8, false))
                .thenThrow(new OptimisticLockingFailureException("internal sql"));

        command("/notices cd");
        TelegramText response = click("1 停用");

        assertThat(response.text()).contains("409", "刷新").doesNotContain("internal sql");
        verify(content).listNotices(CD, FIRST);
    }
}
