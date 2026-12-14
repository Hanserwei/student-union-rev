package com.studentunion.telegrambot.handler.review;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.report.api.ReportReviewSnapshot;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.handler.review.query.ReviewListing;
import com.studentunion.telegrambot.handler.review.query.ReviewReport;
import com.studentunion.telegrambot.state.BotCallbackRepository;

import static com.studentunion.telegrambot.handler.BotTextFormatter.code;
import static com.studentunion.telegrambot.handler.BotTextFormatter.escapeHtml;
import static com.studentunion.telegrambot.handler.review.ReviewKeyboard.target;

/** 只选择审核所需的纯文字字段。动态文本不能让 Telegram 自动识别出联系方式或生成外链预览。 */
@Component
final class ReviewCards {
    private final BotCallbackRepository callbacks;
    private final ConsoleLinkBuilder console;

    ReviewCards(BotCallbackRepository callbacks, ConsoleLinkBuilder console) {
        this.callbacks = callbacks;
        this.console = console;
    }

    ReviewKeyboard keyboard(TelegramOperator operator) {
        return new ReviewKeyboard(callbacks, operator);
    }

    /** 凭证只显示可审阅数量，链接使用固定路径与已经核验归属的报告标识。 */
    TelegramText report(TelegramOperator operator, ReviewReport report) {
        ReportReviewSnapshot item = report.detail();
        CityCode city = report.city();
        UUID id = item.reportId();
        ReviewKeyboard keyboard = keyboard(operator);
        boolean pending = "PENDING_REVIEW".equals(item.reviewStatus());
        console.link("review", "reports", id.toString())
                .ifPresent(url -> keyboard.link(pending ? "🌐 去后台看图审核" : "🌐 打开审核台", url));
        if (pending) {
            keyboard.add("驳回报告", ReviewAction.REJECT, target(city, id), item.version());
        } else if (report.isCompliant()) {
            keyboard.add("紧急撤销合规", ReviewAction.REVOKE_REPORT, target(city, id), item.version());
        }
        String status = switch (item.reviewStatus()) {
            case "PENDING_REVIEW" -> "待审";
            case "REJECTED" -> "已驳回";
            case "APPROVED" -> report.isCompliant() ? "已通过" : "合规已失效";
            default -> "请在 Web 后台核对";
        };
        keyboard.back(city);
        // 提交时间和版本均取自同一次授权详情查询。
        return keyboard.html("""
                <b>报告 · %s · %s</b>
                %s
                关联档案 %s
                正文摘录 %s
                可审阅凭证 %d 份
                版本 %d
                提交时间 %s""".formatted(escapeHtml(city.value()), status, code(id.toString()),
                htmlName(item.displayCode(), item.stageName()),
                escapeHtml(OperatorText.summary(item.excerpt(), 64)), item.evidenceCount(), item.version(),
                code(item.createdAt().toString())));
    }

    /** 仅已核验档案开放紧急撤销；公开引用须先补齐版本才能产生确认按钮。 */
    TelegramText listing(TelegramOperator operator, ReviewListing item) {
        UUID id = item.id();
        ReviewKeyboard keyboard = keyboard(operator);
        String status = switch (item.complianceStatus()) {
            case "PENDING" -> {
                console.link("review", "listings", id.toString())
                        .ifPresent(url -> keyboard.link("🌐 去后台看图审核", url));
                yield "待核验，请在 Web 后台核验";
            }
            case "VERIFIED" -> {
                ReviewAction action = item.version() == null
                        ? ReviewAction.REVOKE_PUBLIC_LISTING
                        : ReviewAction.REVOKE_LISTING;
                keyboard.add("紧急撤销核验", action, target(item.city(), id), item.version());
                yield "已核验";
            }
            default -> "核验已失效";
        };
        keyboard.back(item.city());
        String version = item.version() == null ? "请在 Web 后台核对版本" : "版本 " + item.version();
        return keyboard
                .html("<b>档案 · " + escapeHtml(item.city().value()) + " · " + status + "</b>\n" + code(id.toString())
                        + "\n" + htmlName(item.displayCode(), item.stageName()) + "\n" + version);
    }

    /** 无法确认归属时，不回显目标、状态或任何城市，仅给出通用审核入口。 */
    TelegramText unavailableListing(TelegramOperator operator) {
        ReviewKeyboard keyboard = keyboard(operator);
        console.link("review", "listings").ifPresent(url -> keyboard.link("🌐 打开审核台", url));
        return keyboard.message("当前审核范围内未找到可查看的档案。已核验但未公开的档案请在 Web 后台处理。");
    }

    TelegramText versionPrompt(TelegramOperator operator, CityCode city, UUID id) {
        ReviewKeyboard keyboard = keyboard(operator);
        console.link("review", "listings", id.toString()).ifPresent(url -> keyboard.link("🌐 打开审核台", url));
        return keyboard.message("撤销核验 · " + city.value() + "\n" + id
                + "\n请回复 Web 后台该档案的当前版本号，再填写撤销理由。发送 /cancel 可取消。");
    }

    private static String htmlName(String displayCode, String stageName) {
        return code(OperatorText.summary(displayCode, 20)) + " · " + escapeHtml(OperatorText.summary(stageName, 22));
    }

    static String name(String code, String stageName) {
        return OperatorText.summary(code, 20) + " · " + OperatorText.summary(stageName, 22);
    }
}
