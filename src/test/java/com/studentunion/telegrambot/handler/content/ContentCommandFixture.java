package com.studentunion.telegrambot.handler.content;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;

import com.studentunion.content.api.ContentChangeSnapshot;
import com.studentunion.content.api.ContentItemBrief;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.telegrambot.handler.review.CommandTestChat;
import com.studentunion.telegrambot.handler.review.query.ReviewQueryService;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.textCards;
import static org.mockito.Mockito.mock;

/** 默认使用管理员，测试可在收到按钮后切换同账号的实时角色。 */
abstract class ContentCommandFixture extends CommandTestChat {
    static final UUID ID = UUID.randomUUID();
    static final CityCode CD = new CityCode("cd");
    static final PageQuery FIRST = PageQuery.of(0, 5);
    static final ContentChangeSnapshot SAVED = new ContentChangeSnapshot(ID, 9L);

    final ContentOpsPort content = mock();
    final ReportOpsPort reports = mock();
    final ReviewCityAuthorizer authorization = mock();
    final ReviewQueryService queries = mock();
    private final ContentCommandHandler handler = new ContentCommandHandler(textCards(api, callbacks),
            new ContentListService(content, callbacks, links),
            new ReportPinControls(queries, authorization, reports, callbacks));

    @BeforeEach
    void asAdmin() {
        operator = ADMIN;
    }

    @Override
    protected ContentCommandHandler handler() {
        return handler;
    }

    static PageResult<ContentItemBrief> page(ContentItemBrief item) {
        return new PageResult<>(List.of(item), FIRST, 1);
    }

    static ContentItemBrief notice(boolean enabled) {
        return new ContentItemBrief(ID, "cd", "本城通知", enabled, null, null, null, 8);
    }
}
