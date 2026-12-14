package com.studentunion.telegrambot.handler.review;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import com.studentunion.shared.error.BusinessException;

/** 仅列出允许在聊天中执行的动作。通过审核的入口是管理台 URL，不签发回调。 */
enum ReviewAction {
    CITIES, HOME, REPORTS, LISTINGS, REPORT, LISTING,
    /** 先选预设或输入自定义理由，再由对话中的确认按钮提交。 */
    REJECT,
    /** 固定编号映射到仍然启用的驳回理由，停用编号不得重新分配。 */
    PRESET,
    /** 自填理由只保存在当前操作员的短期对话中。 */
    CUSTOM,
    /** 按原报告摘要版本撤销合规并取消置顶。 */
    REVOKE_REPORT,
    /** 按管理员读取的档案版本撤销核验并同步下架。 */
    REVOKE_LISTING,
    /** 公开档案引用缺少版本，需要先向审核员收集 Web 版本。 */
    REVOKE_PUBLIC_LISTING,
    /** 仅能确认相同操作员当前未过期的那一轮决策。 */
    CONFIRM;

    static Set<String> routes() {
        return Arrays.stream(values()).map(ReviewAction::route).collect(Collectors.toUnmodifiableSet());
    }

    static ReviewAction from(String route) {
        return Arrays.stream(values()).filter(action -> action.route().equals(route)).findFirst()
                .orElseThrow(() -> new BusinessException("审核操作已失效，请重新打开工作台"));
    }

    String route() {
        return "review." + name().toLowerCase(Locale.ROOT);
    }
}
