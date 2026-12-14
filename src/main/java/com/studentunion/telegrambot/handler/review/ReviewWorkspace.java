package com.studentunion.telegrambot.handler.review;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.report.api.ReportQueueBrief;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.banner.ReviewMetrics;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.review.query.ReviewQueryService;
import com.studentunion.telegrambot.state.BotCallbackRepository;

import static com.studentunion.telegrambot.handler.review.ReviewKeyboard.city;
import static com.studentunion.telegrambot.handler.review.ReviewKeyboard.target;

/** 城市选择、待办统计和两个互相独立的队列。翻页时重新读取当前城市的授权和数据。 */
@Component
final class ReviewWorkspace {
    private static final int PAGE_SIZE = 5;
    private static final int CITIES_PER_PAGE = 8;

    private final ReviewQueryService queries;
    private final ReportOpsPort reports;
    private final CatalogOpsPort catalog;
    private final BotCallbackRepository callbacks;
    private final BotCardPresenter presenter;

    ReviewWorkspace(ReviewQueryService queries, ReportOpsPort reports,
            CatalogOpsPort catalog, BotCallbackRepository callbacks, BotCardPresenter presenter) {
        this.queries = queries;
        this.reports = reports;
        this.catalog = catalog;
        this.callbacks = callbacks;
        this.presenter = presenter;
    }

    /** 分城授权可能在两次翻页之间缩小，重新计算末页，避免在空页上失去选择入口。 */
    TelegramText choose(TelegramOperator operator, int page) {
        List<CityCode> granted = queries.cities(operator.actor());
        var keyboard = new ReviewKeyboard(callbacks, operator);
        int current = Math.min(page, (granted.size() - 1) / CITIES_PER_PAGE);
        int start = current * CITIES_PER_PAGE;
        int end = Math.min(start + CITIES_PER_PAGE, granted.size());
        for (CityCode code : granted.subList(start, end)) {
            keyboard.add(code.value(), ReviewAction.HOME, city(code), null);
        }
        if (current > 0) {
            keyboard.add("上一页", ReviewAction.CITIES, JsonNodeFactory.instance.objectNode().put("page", current - 1),
                    null);
        }
        if (end < granted.size()) {
            keyboard.add("下一页", ReviewAction.CITIES, JsonNodeFactory.instance.objectNode().put("page", current + 1),
                    null);
        }
        return keyboard.message("请选择审核城市");
    }

    /** 先复核目标城市，进入中心时默认显示首个授权城市的待审报告。 */
    void show(TelegramOperator operator, @Nullable TelegramMessage original, @Nullable CityCode requested,
            ReviewAction action, int index) {
        List<CityCode> granted = queries.cities(operator.actor());
        CityCode code = requested == null ? granted.getFirst() : requested;
        queries.requireCity(operator.actor(), code);
        ReviewMetrics counts = ReviewMetrics.from(reports.reviewStats(operator.actor(), code),
                catalog.reviewStats(operator.actor(), code));
        var keyboard = new ReviewKeyboard(callbacks, operator);
        keyboard.tabs(code, counts, action);
        if (granted.size() > 1) {
            keyboard.add("切换城市 · " + code.value(), ReviewAction.CITIES,
                    JsonNodeFactory.instance.objectNode().put("page", 0), null);
        }
        TelegramText card = queue(operator, code, action, index, keyboard);
        presenter.show(operator, original, card, () -> counts.banner("审核中心", code.value()));
    }

    /** 审核提交后重新按原城市授权读取计数，不把决定或理由交给渲染器。 */
    BannerSpec banner(TelegramOperator operator, CityCode code) {
        queries.requireCity(operator.actor(), code);
        return ReviewMetrics
                .from(reports.reviewStats(operator.actor(), code), catalog.reviewStats(operator.actor(), code))
                .banner("审核中心", code.value());
    }

    /** 每页最多五个脱敏目标，点选时重新读取详情版本。 */
    private TelegramText queue(TelegramOperator operator, CityCode code, ReviewAction action, int index,
            ReviewKeyboard keyboard) {
        PageQuery query = PageQuery.of(index, PAGE_SIZE);
        PageResult<?> page;
        String title;
        if (action == ReviewAction.REPORTS) {
            title = "待审报告";
            PageResult<ReportQueueBrief> result = reports.pendingQueue(operator.actor(), code, query);
            for (ReportQueueBrief row : result.items()) {
                String name = ReviewCards.name(row.displayCode(), row.stageName());
                keyboard.add(name + " · 凭证 " + row.evidenceCount() + " · " + row.reportId().toString().substring(0, 8),
                        ReviewAction.REPORT,
                        target(code, row.reportId()), null);
            }
            page = result;
        } else {
            title = "待核验档案";
            PageResult<CatalogListingBrief> result = catalog.reviewQueue(operator.actor(), code, query);
            for (CatalogListingBrief row : result.items()) {
                if (code.value().equals(row.cityCode())) {
                    keyboard.add(ReviewCards.name(row.displayCode(), row.stageName()), ReviewAction.LISTING,
                            target(code, row.id()), null);
                }
            }
            page = result;
        }
        if (index > 0) {
            keyboard.add("上一页", action, city(code).put("page", index - 1), null);
        }
        if (page.hasNext() && query.offset() + query.size() <= PageQuery.MAX_OFFSET) {
            keyboard.add("下一页", action, city(code).put("page", index + 1), null);
        }
        keyboard.add(BotCardPresenter.REFRESH, action, city(code).put("page", index), null);
        return keyboard
                .message("审核中心 · " + code.value() + "\n" + title + " " + page.totalElements() + " 份\n第 " + (index + 1)
                        + " 页"
                        + (page.isEmpty() ? "，本页暂无待办" : "，点击查看摘要"));
    }
}
