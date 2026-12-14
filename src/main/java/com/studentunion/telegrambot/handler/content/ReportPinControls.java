package com.studentunion.telegrambot.handler.content;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.report.api.ReportPinSnapshot;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.review.query.ReviewQueryService;
import com.studentunion.telegrambot.handler.review.query.ReviewReport;
import com.studentunion.telegrambot.state.BotCallbackAction;

/** 报告置顶入口只展示合规有效报告的开关，使用当前管理员身份和最初阅读的版本提交。 */
@Component
final class ReportPinControls {
    static final String PIN = "content.report_pin";

    private final ReviewQueryService queries;
    private final ReviewCityAuthorizer authorization;
    private final ReportOpsPort reports;
    private final BotCardPresenter presenter;

    ReportPinControls(ReviewQueryService queries, ReviewCityAuthorizer authorization, ReportOpsPort reports,
            BotCardPresenter presenter) {
        this.queries = queries;
        this.authorization = authorization;
        this.reports = reports;
        this.presenter = presenter;
    }

    TelegramText show(TelegramOperator operator, UUID id) {
        return render(operator, queries.report(operator.actor(), id));
    }

    /** 冲突后按原城市重新检查授权和合规状态，不跨城搜索。 */
    TelegramText refresh(TelegramOperator operator, JsonNode target) {
        var city = new CityCode(target.required("city").asString());
        UUID id = UUID.fromString(target.required("id").asString());
        return render(operator, queries.report(operator.actor(), city, id));
    }

    /** 成功直接使用保存回执。冲突交由私聊事务在回滚后重签只读导航。 */
    TelegramText change(TelegramOperator operator, BotCallbackAction button) {
        var city = new CityCode(button.payload().required("city").asString());
        authorization.requireReview(operator.actor(), city);
        UUID id = UUID.fromString(button.payload().required("id").asString());
        boolean pinned = button.payload().required("pinned").asBoolean();
        Long version = button.expectedVersion();
        if (version == null) {
            throw new BusinessException("按钮版本已失效，请重新查看报告置顶状态");
        }
        ReportPinSnapshot saved = reports.pinReport(id, pinned, version, city.value(), operator.actor());
        return controls(operator, city, id, saved, "更新成功。\n");
    }

    private TelegramText render(TelegramOperator operator, ReviewReport report) {
        if (!report.isCompliant()) {
            return new TelegramText("仅已通过且合规有效的报告可以调整置顶。", null, null);
        }
        var status = new ReportPinSnapshot(report.detail().pinned(), report.detail().version());
        return controls(operator, report.city(), report.detail().reportId(), status, "");
    }

    private TelegramText controls(TelegramOperator operator, CityCode city, UUID id, ReportPinSnapshot state,
            String notice) {
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("city", city.value())
                .put("id", id.toString()).put("pinned", !state.pinned());
        var button = new BotCallbackAction(PIN, data, state.version(), null);
        InlineKeyboardButton control = presenter.button(operator, state.pinned() ? "取消置顶" : "置顶", button);
        String text = notice + "报告 · " + city.value() + "\n" + id + "\n"
                + (state.pinned() ? "已置顶" : "未置顶") + " · 版本 " + state.version();
        return new TelegramText(text, null, new InlineKeyboardMarkup(List.of(List.of(control))));
    }
}
