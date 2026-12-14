package com.studentunion.telegrambot.handler;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.DomainException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.error.ServiceUnavailableException;
import com.studentunion.shared.web.trace.RequestIdFilter;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.client.TelegramCallbackQuery;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;

/** 私聊入口统一执行实时鉴权、审计上下文切换和错误翻译，不向聊天返回底层异常。 */
@Component
class BotOperatorExecutor {
    private static final Logger log = LoggerFactory.getLogger(BotOperatorExecutor.class);
    private static final String REJECTED = "请先绑定 Telegram，并确认站内账号已启用且具备管理或审核权限。";

    private final TelegramOperatorLookup operators;
    private final BotSecurityContextRunner security;
    private final TelegramApiClient api;

    BotOperatorExecutor(TelegramOperatorLookup operators, BotSecurityContextRunner security, TelegramApiClient api) {
        this.operators = operators;
        this.security = security;
        this.api = api;
    }

    /** 只有当前操作员才可读取或修改交互状态。路由返回空表示无须补充提示，按钮仍会得到确认。 */
    void execute(long senderId, @Nullable TelegramCallbackQuery query,
            Function<TelegramOperator, @Nullable String> action) {
        Optional<TelegramOperator> operator = operators.findActiveOperator(senderId);
        if (operator.isEmpty()) {
            respond(senderId, query, REJECTED);
            return;
        }
        TelegramOperator actor = operator.orElseThrow();
        security.run(actor, () -> {
            try {
                respond(senderId, query, action.apply(actor));
            } catch (ServiceUnavailableException unavailable) {
                throw unavailable;
            } catch (DomainException failure) {
                respond(senderId, query, describe(failure));
            } catch (TelegramApiException failure) {
                // 处理器可能已提交业务事务，出站消息失败不能导致整个更新反复执行。
                log.warn("Telegram 处理器发送失败，请求号 {}", RequestIdFilter.currentOrNew(), failure);
                // 限流窗口内再次发送只会触发本地拒绝。未知结果仅提示核对，不重建原卡。
                if (failure.statusCode() != 429) {
                    respond(senderId, query, "消息发送失败，请先核对操作结果。");
                }
            } catch (AccessDeniedException denied) {
                respond(senderId, query, "权限不足，请核对角色及城市授权。");
            } catch (OptimisticLockingFailureException stale) {
                respond(senderId, query, BotTextFormatter.conflict(new ConflictException("版本已变更")));
            }
        });
    }

    /** 已完成用例的回复失败不能触发重复写入，尤其是已过期的按钮查询。 */
    private void respond(long senderId, @Nullable TelegramCallbackQuery query, @Nullable String notice) {
        try {
            if (query != null) {
                api.answerCallbackQuery(query, notice == null ? null : BotTextFormatter.truncate(notice, 200));
            } else if (notice != null) {
                api.sendMessage(senderId, BotTextFormatter.truncate(notice, 4096));
            }
        } catch (TelegramApiException failure) {
            log.warn("Telegram 回复失败，请求号 {}", RequestIdFilter.currentOrNew(), failure);
        }
    }

    private static String describe(DomainException failure) {
        return switch (failure) {
            case ConflictException conflict -> BotTextFormatter.conflict(conflict);
            case ForbiddenException ignored -> "权限不足，请核对角色及城市授权。";
            case ResourceNotFoundException ignored -> "未找到目标，可能已删除或不在当前权限范围内。";
            default -> "操作未完成：" + Objects.requireNonNullElse(failure.getMessage(), "请核对输入");
        };
    }
}
