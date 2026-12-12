package com.studentunion.telegrambot.handler.review;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.handler.review.query.ReviewQueryService;
import com.studentunion.telegrambot.handler.review.query.ReviewReport;

/** 私聊操作员已由分发器核验为审核员或管理员。每个入口再按当前审核城市限定对象。 */
@Component
final class ReviewCommandHandler implements BotCommandHandler {
    private final TelegramApiClient api;
    private final ReviewWorkspace workspace;
    private final ReviewQueryService queries;
    private final ReviewCards cards;
    private final ReviewDecisionService decisions;

    ReviewCommandHandler(TelegramApiClient api, ReviewWorkspace workspace, ReviewQueryService queries,
            ReviewCards cards, ReviewDecisionService decisions) {
        this.api = api;
        this.workspace = workspace;
        this.queries = queries;
        this.cards = cards;
        this.decisions = decisions;
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> commands() {
        return Set.of("review", "report", "listing_review");
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> callbackActions() {
        return ReviewAction.routes();
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> conversationSteps() {
        return Set.of(ReviewDecisionService.VERSION, ReviewDecisionService.INPUT, ReviewDecisionService.CONFIRMATION);
    }

    /**
     * 根据命令打开工作台或定位单份摘要，不接受客户端指定审核身份。
     * @throws BusinessException 城市代码或目标标识格式错误
     * @throws ForbiddenException 未获分城授权
     * @throws ResourceNotFoundException 授权范围内查不到报告
     */
    @Override
    public void handleCommand(BotCommandContext context) {
        TelegramOperator operator = context.operator();
        String args = context.arguments();
        TelegramText message = switch (context.command()) {
            case "review" -> args.isEmpty() ? workspace.choose(operator, 0) : workspace.home(operator, city(args));
            case "report" -> {
                ReviewReport report = queries.report(operator.actor(), OperatorText.requireId(context));
                yield cards.report(operator, report, queries.submittedAt(operator.actor(), report));
            }
            case "listing_review" -> listing(operator, OperatorText.requireId(context), null);
            default -> throw new BusinessException("无法识别审核命令");
        };
        api.sendMessage(operator.telegramUserId(), message);
    }

    /**
     * 从服务端按钮快照恢复原城市、目标和版本，每次操作均须重新授权。
     * @throws ForbiddenException 原城市授权失效
     * @throws BusinessException 当前对话与按钮不匹配
     */
    @Override
    public void handleCallback(BotCallbackContext context) {
        TelegramOperator operator = context.operator();
        JsonNode data = context.action().payload();
        ReviewAction action = ReviewAction.from(context.action().actionType());
        TelegramText message = switch (action) {
            case CITIES -> workspace.choose(operator, data.required("page").asInt());
            case HOME -> workspace.home(operator, city(data.required("city").asString()));
            case REPORTS, LISTINGS -> workspace.queue(operator, city(data.required("city").asString()),
                    action, data.required("page").asInt());
            case REPORT -> {
                ReviewReport report = queries.report(operator.actor(), city(data.required("city").asString()),
                        UUID.fromString(data.required("id").asString()));
                Optional<Instant> submittedAt = data.hasNonNull("submittedAt")
                        ? Optional.of(Instant.parse(data.required("submittedAt").asString()))
                        : queries.submittedAt(operator.actor(), report);
                yield cards.report(operator, report, submittedAt);
            }
            case LISTING -> listing(operator, UUID.fromString(data.required("id").asString()),
                    city(data.required("city").asString()));
            default -> decisions.click(operator, action, context.action());
        };
        // 详情单独发送，保留原队列的其余条目和翻页入口；其他步骤就地替换，避免遗留决策按钮。
        if (action == ReviewAction.REPORT || action == ReviewAction.LISTING) {
            api.sendMessage(operator.telegramUserId(), message);
        } else {
            api.editMessageText(context.message(), message);
        }
    }

    /**
     * 接收档案版本或决策理由，合法输入仅推进流程，最终写入始终由确认按钮触发。
     * @throws ForbiddenException 当前操作员已失去原城市授权
     * @throws BusinessException 输入不符合当前步骤的约束
     */
    @Override
    public void handleConversation(BotConversationContext context) {
        api.sendMessage(context.operator().telegramUserId(), decisions.reply(context));
    }

    private TelegramText listing(TelegramOperator operator, UUID id, @Nullable CityCode city) {
        try {
            return cards.listing(operator, queries.listing(operator.actor(), id, city));
        } catch (ResourceNotFoundException missing) {
            return cards.unavailableListing(operator);
        }
    }

    private static CityCode city(String text) {
        if (!text.matches(CityCode.REGEX)) {
            throw new BusinessException("请在 /review 后填写正确的城市代码");
        }
        return new CityCode(text);
    }
}
