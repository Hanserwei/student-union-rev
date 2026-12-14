package com.studentunion.telegrambot.handler.catalog;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogListingSnapshot;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.common.BotCommandChat;
import com.studentunion.telegrambot.state.BotConversationRepository;
import com.studentunion.telegrambot.testsupport.BotConversationStub;

import static com.studentunion.telegrambot.handler.common.BotCommandChat.ADMIN;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.command;
import static com.studentunion.telegrambot.testsupport.BotTestSettings.deliver;
import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static com.studentunion.telegrambot.testsupport.BotTestSettings.textCards;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/** 每个用例独立组装真实处理器和键盘。检索与详情刻意相差一个版本，确保按钮使用详情快照。 */
final class CatalogCommandFixture {
    static final CityCode CITY = new CityCode("cd");
    static final UUID ID = UUID.randomUUID();
    static final PageQuery SEARCH = PageQuery.of(0, 5);
    static final CatalogListingBrief MATCH = new CatalogListingBrief(ID, "cd", "A01", "小雨",
            AvailabilityStatus.OPEN, "DRAFT", "PENDING", 6);
    static final CatalogListingSnapshot PUBLISHED = new CatalogListingSnapshot(ID, "cd", "A01", "小雨",
            AvailabilityStatus.OPEN, "PUBLISHED", "VERIFIED", 12, null, 7);
    static final CatalogListingSnapshot VERIFIED = new CatalogListingSnapshot(ID, "cd", "A01", "小雨",
            AvailabilityStatus.RESTING, "UNPUBLISHED", "VERIFIED", 8, null, 7);

    final BotCommandChat chat = new BotCommandChat();
    final CatalogOpsPort catalog = mock();
    final BotConversationRepository conversations = spy(new BotConversationStub());
    final CatalogCommandHandler handler;

    CatalogCommandFixture() {
        this("https://console.example.org");
    }

    CatalogCommandFixture(String consoleUrl) {
        var links = new ConsoleLinkBuilder(properties(Map.of("app.telegram-bot.console-base-url", consoleUrl)));
        BotCardPresenter presenter = textCards(chat.api(), chat.callbacks());
        handler = new CatalogCommandHandler(presenter, conversations,
                new ListingCommandService(catalog, presenter, links), new CollectionCommandService(catalog, presenter));
    }

    void open(CatalogListingSnapshot snapshot) {
        when(catalog.searchListings(null, "A01", SEARCH)).thenReturn(new PageResult<>(List.of(MATCH), SEARCH, 1));
        when(catalog.listingDetail(ID, CITY)).thenReturn(snapshot);

        handler.handleCommand(command(ADMIN, "listing A01"));
    }

    void click(String label) {
        deliver(() -> handler.handleCallback(chat.click(ADMIN, label)));
    }
}
