package com.studentunion.telegrambot.handler.review;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.report.api.ReportReviewSnapshot;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("审核理由与二次确认")
class ReviewCommandDecisionTests extends ReviewCommandFixture {

    @Test
    @DisplayName("从两个预设中选择理由，只有最终确认才驳回原版本")
    void confirmsPreset() {
        rejectOptions();
        assertThat(buttons()).extracting(InlineKeyboardButton::text)
                .containsExactly("发布授权不完整", "报告内容与凭证不符", "自定义理由", "← 返回审核中心", "← 返回首页");

        click("报告内容与凭证不符");
        noReject();
        click("确认驳回报告");

        verify(reports).rejectReport(operator.actor(), CD, REPORT, 9L, "报告内容与凭证不符");
        assertThat(conversations.findActive(operator)).isEmpty();
    }

    @Test
    @DisplayName("旧版已移除的理由按钮按失效处理，不会切换到其他理由")
    void rejectsRetiredPreset() {
        pendingReport();
        var priorButton = new BotCallbackAction(ReviewAction.PRESET.route(),
                ReviewKeyboard.target(CD, REPORT).put("preset", 0), 9L, null);

        assertThatThrownBy(() -> click(priorButton)).isInstanceOf(BusinessException.class).hasMessageContaining("失效");

        assertThat(conversations.findActive(operator)).isEmpty();
        noReject();
    }

    @Test
    @DisplayName("升级前已经选择停用理由但尚未确认的旧步骤失效，不写驳回决定")
    void refusesRetiredPendingReason() {
        BotCallbackAction old = legacyConfirmation("成年资格证明不足");

        assertThatThrownBy(() -> click(old)).isInstanceOf(BusinessException.class).hasMessageContaining("失效");

        noReject();
        assertThat(conversations.findActive(operator)).isEmpty();
    }

    @Test
    @DisplayName("升级前已填写的其他自定义理由仍可按原版本提交")
    void preservesOldCustomReason() {
        BotCallbackAction old = legacyConfirmation("材料有误");

        click(old);

        verify(reports).rejectReport(operator.actor(), CD, REPORT, 9L, "材料有误");
    }

    @Test
    @DisplayName("新步骤明确填写的自定义理由不受旧预设文字判定影响")
    void acceptsExplicitCustomReason() {
        rejectOptions();
        click("自定义理由");
        reply("成年资格证明不足");

        click("确认驳回报告");

        verify(reports).rejectReport(operator.actor(), CD, REPORT, 9L, "成年资格证明不足");
    }

    @Test
    @DisplayName("自定义理由去掉两侧空白，确认前不写入，快照外的按钮不留自由文本")
    void submitsCustomReason() {
        rejectOptions();
        click("自定义理由");

        TelegramText confirmation = reply("  授权书已过期  ");

        assertThat(confirmation.text()).doesNotContain("授权书已过期").contains(REPORT.toString(), "版本 9", "/cancel");
        BotCallbackAction button = action("确认驳回报告");
        assertThat(button.expectedVersion()).isEqualTo(9);
        assertThat(button.payload().toString()).doesNotContain("授权书已过期");
        noReject();

        click("确认驳回报告");

        verify(reports).rejectReport(operator.actor(), CD, REPORT, 9L, "授权书已过期");
        assertThat(conversations.findActive(operator)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "/report", "电话 13800000000", "https://private.example.org", "token=private"})
    @DisplayName("非文字、空白、误发命令或敏感输入不能进入确认步骤")
    void rejectsInvalidReason(@Nullable String reason) {
        rejectOptions();
        click("自定义理由");

        assertThatThrownBy(() -> reply(reason)).isInstanceOf(BusinessException.class);

        assertThat(conversations.findActive(operator)).hasValueSatisfying(step -> {
            assertThat(step.stepType()).isEqualTo(ReviewDecisionService.INPUT);
            assertThat(step.payload().has("reason")).isFalse();
        });
        noReject();
    }

    @Test
    @DisplayName("超过 500 字的审核理由不得生成确认卡")
    void rejectsLongReason() {
        rejectOptions();
        click("自定义理由");

        assertThatThrownBy(() -> reply("文".repeat(501))).isInstanceOf(BusinessException.class);
        noReject();
    }

    @Test
    @DisplayName("输入理由前撤回分城，清理步骤并拒绝继续")
    void losesAccessDuringInput() {
        rejectOptions();
        click("自定义理由");
        withdrawGrant();

        assertThatThrownBy(() -> reply("授权不明")).isInstanceOf(ForbiddenException.class);

        noReject();
        assertThat(conversations.findActive(operator)).isEmpty();
    }

    @Test
    @DisplayName("确认前撤回分城不能提交已选择的预设")
    void losesAccessAtConfirmation() {
        rejectOptions();
        click("发布授权不完整");
        withdrawGrant();

        assertThatThrownBy(() -> click("确认驳回报告")).isInstanceOf(ForbiddenException.class);

        noReject();
        assertThat(conversations.findActive(operator)).isEmpty();
    }

    @Test
    @DisplayName("取消后重开同一目标，旧确认按钮不能代交新理由")
    void cancelsAndRestarts() {
        rejectOptions();
        click("发布授权不完整");
        BotCallbackAction old = action("确认驳回报告");
        conversations.clear(operator);
        rejectOptions();
        click("报告内容与凭证不符");

        assertThatThrownBy(() -> click(old)).isInstanceOf(BusinessException.class);

        noReject();
        assertThat(conversations.findActive(operator)).isPresent();
    }

    @Test
    @DisplayName("版本冲突结束对话，刷新只重读原城报告，不补写新版本")
    void conflictRefreshesSummary() {
        rejectOptions();
        click("发布授权不完整");
        when(reports.rejectReport(operator.actor(), CD, REPORT, 9L, "发布授权不完整"))
                .thenThrow(new ConflictException("其他人已处理"));

        TelegramText conflict = click("确认驳回报告");

        assertThat(conflict.text()).contains("409", "刷新");
        assertThat(conversations.findActive(operator)).isEmpty();
        assertThat(click("↻ 刷新").text()).contains(REPORT.toString());
        verify(reports).rejectReport(operator.actor(), CD, REPORT, 9L, "发布授权不完整");
    }

    @Test
    @DisplayName("已通过且合规的报告只能紧急撤销，理由确认后按原版本提交")
    void revokesReport() {
        when(reports.reviewDetail(operator.actor(), CD, REPORT)).thenReturn(new ReportReviewSnapshot(
                REPORT, LISTING, "A12", "小雪", "摘要", 0, true, false, "APPROVED", "VERIFIED", true, SUBMITTED, 10));

        command("/report " + REPORT);
        assertThat(buttons()).extracting(InlineKeyboardButton::text).containsExactly("🌐 打开审核台", "紧急撤销合规", "← 返回审核中心",
                "← 返回首页");
        click("紧急撤销合规");
        reply("授权撤回");
        verify(reports, never()).revokeReport(any(), any(), any(), anyLong(), any());
        click("确认撤销合规");

        verify(reports).revokeReport(operator.actor(), CD, REPORT, 10L, "授权撤回");
        assertThat(conversations.findActive(operator)).isEmpty();
    }

    @Test
    @DisplayName("已核验档案提示下架影响，理由确认后撤销核验")
    void revokesListing() {
        operator = ADMIN;
        verifiedListing();

        command("/listing_review " + LISTING);
        click("紧急撤销核验");
        assertThat(reply("发布授权撤回").text()).contains("同步下架");
        verify(catalog, never()).revokeListingVerification(any(), any(), any(), anyLong(), any());
        click("确认撤销核验");

        verify(catalog).revokeListingVerification(operator.actor(), CD, LISTING, 17L, "发布授权撤回");
        assertThat(conversations.findActive(operator)).isEmpty();
    }

    private void rejectOptions() {
        pendingReport();
        command("/report " + REPORT);
        click("驳回报告");
    }

    private void withdrawGrant() {
        doThrow(new ForbiddenException("已撤权")).when(authorization).requireReview(operator.actor(), CD);
    }

    private void noReject() {
        verify(reports, never()).rejectReport(any(), any(), any(), anyLong(), any());
    }

    private BotCallbackAction legacyConfirmation(String reason) {
        rejectOptions();
        click("发布授权不完整");
        BotCallbackAction action = action("确认驳回报告");
        BotConversation step = conversations.findActive(operator).orElseThrow();
        ObjectNode legacy = (ObjectNode) step.payload().deepCopy();
        legacy.remove("reasonVersion");
        legacy.put("reason", reason);
        conversations.save(operator, new BotConversation(step.stepType(), legacy));
        return action;
    }
}
