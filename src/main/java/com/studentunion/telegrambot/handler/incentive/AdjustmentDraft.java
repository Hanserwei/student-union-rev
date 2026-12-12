package com.studentunion.telegrambot.handler.incentive;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.incentive.api.AccountAdjustmentCommand;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.handler.identity.MemberAdminChat;
import com.studentunion.telegrambot.handler.identity.MemberTarget;
import com.studentunion.telegrambot.state.BotCallbackAction;

/**
 * 已定位会员、尚未入账的调账意图。同一份数据生成摘要和最终命令，方向独立于正整数金额。
 * @param member 待调账的站内会员
 * @param kind 可用积分 POINTS 或信誉 REPUTATION
 * @param direction 增加 CREDIT 或扣减 DEBIT
 * @param amount 变动点数，必须是 long 范围内的正整数
 */
record AdjustmentDraft(MemberTarget member, String kind, String direction, long amount) {
    private static final Pattern ARGUMENTS = Pattern.compile("(\\S+)\\s+(points|rep)\\s+([+-])\\s+([0-9]+)");
    private static final String USAGE = "用法 /adjust <用户名或 UUID> <points|rep> <+|-> <正整数金额>";

    /** 旧步骤或按钮若含未知账本、方向或金额，不得按默认分支展示并继续提交。 */
    AdjustmentDraft {
        if (!("POINTS".equals(kind) || "REPUTATION".equals(kind))
                || !("CREDIT".equals(direction) || "DEBIT".equals(direction)) || amount <= 0) {
            throw new ConflictException("调账参数已失效");
        }
    }

    /** 在定位账号前验证账本、方向与金额，禁止将溢出、符号或小数静默转换为另一笔金额。 */
    static AdjustmentDraft parse(IdentityOpsPort identity, String arguments) {
        Matcher match = ARGUMENTS.matcher(arguments);
        if (!match.matches()) {
            throw new BusinessException(USAGE);
        }
        long amount = parseAmount(match.group(4));
        MemberTarget member = MemberTarget.resolve(identity, match.group(1));
        String kind = "points".equals(match.group(2)) ? "POINTS" : "REPUTATION";
        String direction = "+".equals(match.group(3)) ? "CREDIT" : "DEBIT";
        return new AdjustmentDraft(member, kind, direction, amount);
    }

    static long parseAmount(String input) {
        long amount;
        try {
            amount = Long.parseLong(input);
        } catch (NumberFormatException overflow) {
            throw new BusinessException("调账金额超出整数范围。");
        }
        if (amount <= 0) {
            throw new BusinessException("调账金额必须为正整数。");
        }
        return amount;
    }

    static AdjustmentDraft from(JsonNode data) {
        JsonNode amount = data.path("amount");
        if (!amount.isIntegralNumber() || !amount.canConvertToLong()) {
            throw new ConflictException("调账金额已失效");
        }
        return new AdjustmentDraft(MemberTarget.from(data), data.path("kind").stringValue(""),
                data.path("direction").stringValue(""), amount.longValue());
    }

    /** @throws ConflictException 旧按钮缺少幂等键，禁止在执行阶段重新分配 */
    AccountAdjustmentCommand command(BotCallbackAction action) {
        if (action.idempotencyKey() == null) {
            throw new ConflictException("调账确认缺少幂等键");
        }
        String reason = MemberAdminChat.reason(action.payload().path("reason").stringValue(null));
        return new AccountAdjustmentCommand(kind, direction, amount, action.idempotencyKey(), reason);
    }

    ObjectNode payload() {
        return member.payload().put("kind", kind).put("direction", direction).put("amount", amount);
    }

    String summary() {
        String ledger = "POINTS".equals(kind) ? "可用积分" : "信誉";
        String change = "CREDIT".equals(direction) ? "增加 +" : "扣减 -";
        return member.label() + "\n" + ledger + " " + change + amount;
    }
}
