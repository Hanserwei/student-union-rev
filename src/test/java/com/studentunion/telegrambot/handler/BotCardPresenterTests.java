package com.studentunion.telegrambot.handler;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.banner.BannerCardRenderer;
import com.studentunion.telegrambot.banner.BannerProperties;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramPhotoSize;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.state.BotCallbackStore;
import com.studentunion.telegrambot.state.BotCommitActions;

import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("图文卡片发送与故障降级")
class BotCardPresenterTests {
    private final TelegramApiClient api = mock();
    private final BotCallbackStore callbacks = mock();
    private final BannerCardRenderer renderer = mock();
    private final TelegramOperator actor = operator(14);
    private final TelegramText card = new TelegramText("<b>工作台</b>", "HTML", null);
    private final BannerSpec stats = mock();

    @Test
    @DisplayName("关闭头图后对旧照片新发纯文本，不会误用文本编辑")
    void disabled() {
        var presenter = new BotCardPresenter(api, callbacks, new BannerProperties(false, null), renderer);
        var original = new TelegramMessage(42, new TelegramChat(14, "private"), null, 1, null,
                List.of(new TelegramPhotoSize(1200, 460)));

        presenter.home(actor, original, card, stats);

        verify(api).sendMessage(14, card);
        verifyNoInteractions(renderer);
        verifyNoMoreInteractions(api);
    }

    @Test
    @DisplayName("事务提交之前不绘图和出站，渲染故障只影响本次图片")
    void defersAndFallsBack() {
        var presenter = new BotCardPresenter(api, callbacks, new BannerProperties(true, null), renderer);
        when(renderer.render(stats)).thenThrow(new IllegalStateException());
        var pending = new BotCommitActions();
        pending.capture(() -> {
            presenter.home(actor, null, card, stats);
            return null;
        });
        verifyNoInteractions(api, renderer);

        pending.send();

        verify(api).sendMessage(14, card);
        verifyNoMoreInteractions(api);
    }

    @Test
    @DisplayName("上传失败后重用原配文和键盘发送文字消息")
    void fallsBackAfterUploadFailure() {
        var presenter = new BotCardPresenter(api, callbacks, new BannerProperties(true, null), renderer);
        when(renderer.render(stats)).thenReturn(new byte[]{1});
        when(api.sendPhoto(eq(14L), any())).thenThrow(mock(TelegramApiException.class));

        presenter.home(actor, null, card, stats);

        verify(api).sendMessage(14, card);
    }
}
