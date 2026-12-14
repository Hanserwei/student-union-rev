package com.studentunion.telegrambot.handler.review;

import java.util.Collection;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotConversationRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("审核和运营指令的组件注册")
class ReviewCommandRegistrationTests {
    @Test
    @DisplayName("同时扫描两个处理器包能发现全部七条指令，按钮和对话路由不重复")
    void registersBothHandlers() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(ReviewCityAuthorizer.class, () -> mock(ReviewCityAuthorizer.class));
            context.registerBean(ReportOpsPort.class, () -> mock(ReportOpsPort.class));
            context.registerBean(CatalogOpsPort.class, () -> mock(CatalogOpsPort.class));
            context.registerBean(PublicListingLookup.class, () -> mock(PublicListingLookup.class));
            context.registerBean(ContentOpsPort.class, () -> mock(ContentOpsPort.class));
            context.registerBean(BotCardPresenter.class, () -> mock(BotCardPresenter.class));
            context.registerBean(TelegramApiClient.class, () -> mock(TelegramApiClient.class));
            context.registerBean(BotCallbackRepository.class, () -> mock(BotCallbackRepository.class));
            context.registerBean(BotConversationRepository.class, () -> mock(BotConversationRepository.class));
            context.registerBean(ConsoleLinkBuilder.class, () -> mock(ConsoleLinkBuilder.class));

            // 只扫描本次注册的两个包，其他并行交付的处理器不应改变这项测试所需的依赖。
            context.scan("com.studentunion.telegrambot.handler.review", "com.studentunion.telegrambot.handler.content");
            context.refresh();

            Collection<BotCommandHandler> handlers = context.getBeansOfType(BotCommandHandler.class).values();
            assertThat(handlers).hasSize(2);
            assertThat(handlers).flatExtracting(BotCommandHandler::commands).containsExactlyInAnyOrder(
                    "review", "report", "listing_review", "notices", "announcements", "entertainments", "report_pin");
            assertThat(handlers).flatExtracting(BotCommandHandler::callbackActions).doesNotHaveDuplicates();
            assertThat(handlers).flatExtracting(BotCommandHandler::conversationSteps).doesNotHaveDuplicates();
        }
    }
}
