package com.studentunion.telegrambot.handler;

import java.util.UUID;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.OperationReason;
import com.studentunion.shared.error.BusinessException;

/** 各处理器和事件提醒共用的文本边界。过滤可能在纯文本中被识别为联系方式、凭据或链接的字段。 */
public final class OperatorText {
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?i)private_review_evidence|member_only|"
                    + "password|passwd|token|secret|bearer|cookie|authorization|密码|口令|令牌|密钥|微信|电话|手机|QQ|"
                    + "https?:|www\\.|[@/\\\\]|[a-z0-9-]+\\.[a-z]{2,}|(?:\\p{Nd}[- +()]*){7}");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");

    private OperatorText() {}

    /**
     * 引导搜索只接受单行关键词，防止把误发的快捷命令传入检索端口。
     * @throws BusinessException 关键词过长、空白或含有控制字符
     */
    public static String keyword(@Nullable String text) {
        if (text == null || text.isBlank() || text.stripLeading().startsWith("/") || CONTROL.matcher(text).find()
                || text.codePointCount(0, text.length()) > 100) {
            throw new BusinessException("请发送 1–100 字的单行关键词，或返回首页。");
        }
        return text.strip();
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

    /** 拒绝全空白、误发指令和疑似敏感内容，避免把私密数据写入按钮快照和业务审计。 */
    public static boolean invalidReason(@Nullable String input) {
        return input == null || !OperationReason.valid(input)
                || CONTROL.matcher(input).find() || SENSITIVE.matcher(input).find();
    }

    /**
     * 在最终提交时复核服务端快照，旧版按钮也必须满足当前理由约束。
     * @throws BusinessException 理由为空、超过 500 字或包含敏感文本
     */
    public static String requireReason(@Nullable String input) {
        if (input == null || invalidReason(input)) {
            throw new BusinessException("请提供 1 至 500 字非空白理由，勿含指令、联系方式、链接或凭据。");
        }
        return input.strip();
    }
}
