package com.studentunion.telegrambot.handler.review;

import java.util.Optional;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.PublishedListingRef;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramText;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("普通审核员处理已核验档案")
class ReviewCommandPublishedListingTests extends ReviewCommandFixture {
    @Test
    @DisplayName("公开引用没有版本，核对 Web 版本和理由后必须再次确认")
    void asksForWebVersionBeforeReason() {
        publish(CD);
        assertThat(command("/listing_review " + LISTING).text()).contains("小雪", "已核验", "核对版本");

        click("紧急撤销核验");
        assertThat(buttons()).contains(new InlineKeyboardButton("🌐 打开审核台", null,
                "https://console.example.org/app/review/listings/" + LISTING));
        reply("23");
        reply("已撤回授权");
        assertThat(action("确认撤销核验").expectedVersion()).isEqualTo(23L);
        verifyNoInteractions(catalog);
        click("确认撤销核验");

        verify(catalog).revokeListingVerification(operator.actor(), CD, LISTING, 23, "已撤回授权");
        verify(catalog, never()).listingDetail(any(), any());
        assertThat(conversations.findActive(operator)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"-1", "9999999999999999999", "撤销理由", "/review"})
    @DisplayName("版本号无效时不填充默认值，不进入理由步骤")
    void disallowsInvalidVersion(@Nullable String input) {
        publish(CD);
        command("/listing_review " + LISTING);
        click("紧急撤销核验");

        assertThatThrownBy(() -> reply(input)).isInstanceOf(BusinessException.class);

        assertThat(conversations.findActive(operator))
                .hasValueSatisfying(step -> assertThat(step.stepType()).isEqualTo(ReviewDecisionService.VERSION));
        verifyNoInteractions(catalog);
    }

    @Test
    @DisplayName("确认时已撤下的档案不允许由旧公开引用提交")
    void rechecksPublicVisibility() {
        publish(CD);
        command("/listing_review " + LISTING);
        click("紧急撤销核验");
        reply("23");
        reply("授权撤回");
        when(published.findPublishedById(LISTING)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> click("确认撤销核验")).isInstanceOf(ResourceNotFoundException.class);

        verify(catalog, never()).revokeListingVerification(any(), any(), any(), anyLong(), any());
        assertThat(conversations.findActive(operator)).isEmpty();
    }

    @Test
    @DisplayName("异城公开档案也不展示任何摘要或签发撤销按钮")
    void hidesPublishedOutsideScope() {
        publish(CQ);

        TelegramText result = command("/listing_review " + LISTING);

        assertThat(result.text()).doesNotContain("小雪", "cq", "A12", LISTING.toString());
        assertThat(buttons()).extracting(InlineKeyboardButton::url)
                .containsExactly("https://console.example.org/app/review/listings", null);
        verifyNoInteractions(catalog);
        assertThat(buttons()).extracting(InlineKeyboardButton::text).containsExactly("🌐 打开审核台", "← 返回首页");
    }

    @Test
    @DisplayName("待核验队列和公开引用均无法确认目标时仅引导前往 Web")
    void offersNoActionOnMissingVersionOrStatus() {
        when(catalog.pendingListing(operator.actor(), CD, LISTING)).thenReturn(Optional.empty());

        TelegramText result = command("/listing_review " + LISTING);

        assertThat(result.text()).contains("Web 后台").doesNotContain(LISTING.toString());
        assertThat(buttons()).extracting(InlineKeyboardButton::text).containsExactly("🌐 打开审核台", "← 返回首页");
        verify(catalog, never()).listingDetail(any(), any());
    }

    private void publish(CityCode city) {
        var visible = new PublishedListingRef(LISTING, city, "A12", "小雪", AvailabilityStatus.OPEN);
        when(published.findPublishedById(LISTING)).thenReturn(Optional.of(visible));
    }
}
