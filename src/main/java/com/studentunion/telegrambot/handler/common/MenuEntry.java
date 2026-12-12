package com.studentunion.telegrambot.handler.common;

import java.util.Arrays;
import java.util.Locale;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.telegrambot.handler.catalog.CatalogMenu;

/** 业务菜单白名单。必填参数只能由操作员在新命令中提供，按钮不能代填目标或发起写操作。 */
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
    /** 调账只允许显式发送命令，原命令消息编号参与生成幂等键。 */
    ADJUST("人工调账", "<用户名或 UUID> <points|rep> <+|-> <正整数金额>"), RANK("发言日榜", "[YYYY-MM-DD]"),

    AUCTIONS("竞拍列表", "[SCHEDULED|ACTIVE|SETTLED|CANCELLED]"), AUCTION("场次详情", "<场次 UUID>"), OPS("事件与媒体运维", "");

    private final String label;
    private final String arguments;

    MenuEntry(String label, String arguments) {
        this.label = label;
        this.arguments = arguments;
    }

    static MenuEntry from(String command) {
        return Arrays.stream(values()).filter(entry -> entry.command().equals(command)).findFirst()
                .orElseThrow(() -> new BusinessException("菜单已失效，请重新发送 /start"));
    }

    /** 发出旧菜单后权限可能发生变化，点击时按同一份白名单重新判断。 */
    boolean visibleTo(CurrentUser actor) {
        return switch (this) {
            case REVIEW, REPORT, LISTING_REVIEW -> actor.hasAnyRole(ActorRole.REVIEWER, ActorRole.ADMIN);
            default -> actor.hasRole(ActorRole.ADMIN);
        };
    }

    String command() {
        return name().toLowerCase(Locale.ROOT);
    }

    String label() {
        return label;
    }

    String help() {
        return "/" + command() + (arguments.isEmpty() ? "" : " " + arguments) + "  " + label;
    }

    /** 仅无参即可读取的入口允许直达。需要明确目标的操作展示用法，避免把原按钮消息当作用户输入。 */
    boolean opensDirectly() {
        return switch (this) {
            case REVIEW, NOTICES, ANNOUNCEMENTS, ENTERTAINMENTS, RANK, AUCTIONS, OPS -> true;
            default -> false;
        };
    }
}
