package com.studentunion.telegrambot.handler.review;

import java.util.UUID;
import java.util.regex.Pattern;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotTextFormatter;

/** 审核和内容运营私聊共用的文本边界。过滤可能在纯文本中被识别为联系方式、凭据或链接的字段。 */
public final class OperatorText {
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?i)password|passwd|token|secret|bearer|cookie|authorization|密码|口令|令牌|密钥|微信|电话|手机|QQ|"
                    + "https?:|www\\.|[@/\\\\]|[a-z0-9-]+\\.[a-z]{2,}|(?:\\p{Nd}[- +()]*){7}");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");

    private OperatorText() {
    }

    /**
     * 仅接受单个规范 UUID，避免将缩写标识意外解析为另一个有效目标。
     * @throws BusinessException 命令参数为空、含多个参数或 UUID 格式错误
     */
    public static UUID requireId(BotCommandContext context) {
        try {
            UUID id = UUID.fromString(context.arguments());
            if (id.toString().equalsIgnoreCase(context.arguments())) {
                return id;
            }
        } catch (IllegalArgumentException invalid) {
            // 不把原始消息带入错误提示。
        }
        throw new BusinessException("请在 /" + context.command() + " 后填写完整的 UUID");
    }

    /**
     * 将摘要字段限定为一行；疑似敏感的字段整段隐去，避免在截断处残留部分联系方式。
     * @throws IllegalArgumentException 码点上限非正
     */
    public static String summary(String text, int limit) {
        String line = CONTROL.matcher(text).replaceAll(" ").strip();
        return BotTextFormatter.truncate(SENSITIVE.matcher(line).find() ? "（已隐去）" : line, limit);
    }

    /** 理由会写入决策和审计，遇到敏感信息应要求重新输入，避免把掩码作为实际理由。 */
    static boolean invalidReason(String reason) {
        return reason.isBlank() || reason.length() > 1000 || reason.startsWith("/")
                || CONTROL.matcher(reason).find() || SENSITIVE.matcher(reason).find();
    }
}
