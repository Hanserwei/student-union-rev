package com.studentunion.telegrambot.state;

import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

/** 可重复读取的导航白名单。新动作默认一次性消费，不能通过客户端载荷声明可重放。 */
public final class BotNavigation {
    public static final String HOME = "common.home";
    public static final String IDENTITY = "common.whoami";
    public static final String STATS = "common.stats";
    public static final String REVIEW = "review.home";
    public static final String CITIES = "review.cities";
    public static final String REPORTS = "review.reports";
    public static final String REPORT = "review.report";
    public static final String REVIEWS = "review.listings";
    public static final String REVIEW_LISTING = "review.listing";
    public static final String LISTINGS = "catalog.listings";
    public static final String LISTING = "catalog.listing.detail";
    public static final String FIND_LISTING = "catalog.search";
    public static final String COLLECTIONS = "catalog.collections.page";
    public static final String CONTENT = "content.page";
    /** 只按原城市和报告标识重读置顶资格，不携带旧写入意图。 */
    public static final String REPORT_PIN = "content.report_pin.detail";
    public static final String MEMBERS = "identity.members";
    public static final String FIND_MEMBER = "identity.search";
    public static final String MEMBER = "identity.detail";
    public static final String LEDGER = "incentive.ledger";
    public static final String AUCTIONS = "auction.page";
    public static final String AUCTION = "auction.detail";
    public static final String RANKING = "incentive.rank.page";
    public static final String EVENTS = "ops.events";
    public static final String MEDIA = "ops.media";

    private static final Set<String> ROUTES = Set.of(HOME, IDENTITY, STATS, REVIEW, CITIES, REPORTS, REPORT,
            REVIEWS, REVIEW_LISTING, LISTINGS, LISTING, FIND_LISTING, COLLECTIONS, CONTENT, REPORT_PIN, MEMBERS,
            FIND_MEMBER,
            MEMBER, LEDGER, AUCTIONS, AUCTION, RANKING, EVENTS, MEDIA);

    private BotNavigation() {}

    /** 无筛选条件的中心首页。 */
    public static BotCallbackAction to(String route) {
        return to(route, JsonNodeFactory.instance.objectNode());
    }

    /**
     * 构建只读导航，筛选条件及目标仍只存于服务端。
     * @throws IllegalArgumentException 路由未列入只读白名单
     */
    public static BotCallbackAction to(String route, JsonNode data) {
        if (!ROUTES.contains(route)) {
            throw new IllegalArgumentException("该按钮不是导航入口");
        }
        return new BotCallbackAction(route, data, null, null);
    }

    /** 带写入版本或幂等键的动作始终按一次性令牌处理。 */
    public static boolean reusable(BotCallbackAction action) {
        return action.expectedVersion() == null && action.idempotencyKey() == null
                && ROUTES.contains(action.actionType());
    }
}
