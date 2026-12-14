package com.studentunion.telegrambot.handler.common;

import java.util.Locale;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.telegrambot.handler.BotTextFormatter;
import com.studentunion.telegrambot.handler.catalog.CatalogMenu;

/** 按权限分组的快捷命令速查表。 */
enum MenuEntry {
    /** 审核员从这三个入口进入当前分城，提交决定时仍须复核授权。 */
    REVIEW("审核工作台", "[cityCode]"), REPORT("报告摘要", "<报告 UUID>"), LISTING_REVIEW("档案核验摘要", "<档案 UUID>"),

    LISTING("查询档案", CatalogMenu.LISTING_ARGUMENTS), AVAIL("修改营业状态", CatalogMenu.AVAIL_ARGUMENTS),
    /** 复用车库的首页动作，后续翻页沿用原筛选范围。 */
    COLLECTIONS("浏览专区", CatalogMenu.COLLECTIONS_ARGUMENTS),

    NOTICES("通知条", "[cityCode]"), ANNOUNCEMENTS("公告", "[cityCode]"), ENTERTAINMENTS("娱乐文章", "[cityCode]"),
    /** 置顶属于管理员运营操作，不随报告审核权限开放。 */
    REPORT_PIN("报告置顶", "<报告 UUID>"),

    USER("会员治理", "<用户名、UUID 或 Telegram ID>"), ACCOUNT("会员账户", "<用户名或 UUID>"),
    /** 命令调账和会员卡分步调账共用记账用例。 */
    ADJUST("人工调账", "<用户名或 UUID> <points|rep> <+|-> <正整数金额>"), RANK("发言日榜", "[YYYY-MM-DD]"),

    AUCTIONS("竞拍列表", "[SCHEDULED|ACTIVE|SETTLED|CANCELLED]"), AUCTION("场次详情", "<场次 UUID>"), OPS("事件与媒体运维", "");

    private final String label;
    private final String arguments;

    MenuEntry(String label, String arguments) {
        this.label = label;
        this.arguments = arguments;
    }

    /** 只控制命令速查中显示的条目，执行权限由分发器和各业务用例独立核验。 */
    boolean visibleTo(CurrentUser actor) {
        return switch (this) {
            case REVIEW, REPORT, LISTING_REVIEW -> actor.hasAnyRole(ActorRole.REVIEWER, ActorRole.ADMIN);
            default -> actor.hasRole(ActorRole.ADMIN);
        };
    }

    String command() {
        return name().toLowerCase(Locale.ROOT);
    }

    String help() {
        String group = switch (this) {
            case REVIEW -> "审核中心";
            case LISTING -> "档案与专区";
            case NOTICES -> "内容运营";
            case USER -> "会员与积分";
            case RANK -> "竞拍与日榜";
            case OPS -> "系统运维";
            default -> "";
        };
        String heading = group.isEmpty() ? "" : "\n<b>" + group + "</b>\n";
        return heading + "/" + command() + " " + BotTextFormatter.escapeHtml(arguments) + "  " + label;
    }
}
