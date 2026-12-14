package com.studentunion.telegrambot.handler.content;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.report.api.ReportPinSnapshot;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.review.query.ReviewQueryService;
import com.studentunion.telegrambot.handler.review.query.ReviewReport;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;

/** 报告置顶入口只展示合规有效报告的开关，使用当前管理员身份和最初阅读的版本提交。 */
@Component
final class ReportPinControls {
    static final String PIN = "content.report_pin";

    private final ReviewQueryService queries;
    private final ReviewCityAuthorizer authorization;
    private final ReportOpsPort reports;
    private final BotCallbackRepository callbacks;

    ReportPinControls(ReviewQueryService queries, ReviewCityAuthorizer authorization, ReportOpsPort reports,
            BotCallbackRepository callbacks) {
        this.queries = queries;
        this.authorization = authorization;
        this.reports = reports;
        this.callbacks = callbacks;
    }

    TelegramText show(TelegramOperator operator, UUID id) {
        return render(operator, queries.report(operator.actor(), id), "");
    }

    /** 保存回执已经包含新状态和版本，只有冲突才重读详情，以免无谓地重复审核访问。 */
    TelegramText change(TelegramOperator operator, BotCallbackAction button) {
        var city = new CityCode(button.payload().required("city").asString());
        authorization.requireReview(operator.actor(), city);
        UUID id = UUID.fromString(button.payload().required("id").asString());
        boolean pinned = button.payload().required("pinned").asBoolean();
        Long version = button.expectedVersion();
        if (version == null) {
            throw new BusinessException("按钮版本已失效，请重新查看报告置顶状态");
        }
        try {
            ReportPinSnapshot saved = reports.pinReport(id, pinned, version, city.value(), operator.actor());
            return controls(operator, city, id, saved, "更新成功。\n");
        } catch (ConflictException | OptimisticLockingFailureException conflict) {
            return render(operator, queries.report(operator.actor(), city, id), ContentListService.CONFLICT);
        }
    }

    private TelegramText render(TelegramOperator operator, ReviewReport report, String notice) {
        if (!report.isCompliant()) {
            return new TelegramText(notice + "仅已通过且合规有效的报告可以调整置顶。", null, null);
        }
        var status = new ReportPinSnapshot(report.detail().pinned(), report.detail().version());
        return controls(operator, report.city(), report.detail().reportId(), status, notice);
    }

    private TelegramText controls(TelegramOperator operator, CityCode city, UUID id, ReportPinSnapshot state,
            String notice) {
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("city", city.value())
                .put("id", id.toString()).put("pinned", !state.pinned());
        var button = new BotCallbackAction(PIN, data, state.version(), null);
        var control = new InlineKeyboardButton(state.pinned() ? "取消置顶" : "置顶", callbacks.issue(operator, button), null);
        String text = notice + "报告 · " + city.value() + "\n" + id + "\n"
                + (state.pinned() ? "已置顶" : "未置顶") + " · 版本 " + state.version();
        return new TelegramText(text, null, new InlineKeyboardMarkup(List.of(List.of(control))));
    }
}
