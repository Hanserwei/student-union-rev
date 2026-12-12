package com.studentunion.telegrambot.client;

import org.jspecify.annotations.Nullable;

/**
 * 工作台实时生成的 PNG。不得附带用户上传的原图或审核凭证。
 * @param pngBytes 非空的头图字节，构造和读取时都隔离可变数组
 * @param filename 上传文件名，限简单 PNG 文件名
 * @param caption 配文，超过 1024 个码点时安全截短
 * @param parseMode Telegram 格式，空值表示纯文本
 * @param replyMarkup 随照片更新的内联键盘，可为空
 */
public record TelegramPhoto(byte[] pngBytes, String filename, String caption, @Nullable String parseMode,
        @Nullable InlineKeyboardMarkup replyMarkup) {
    private static final int LIMIT = 1024;

    /** @throws IllegalArgumentException 图片为空或上传文件名不合法 */
    public TelegramPhoto {
        if (pngBytes.length == 0 || !filename.matches("[a-zA-Z0-9_-]+\\.png")) {
            throw new IllegalArgumentException("请提供有效的 PNG 头图和文件名");
        }
        pngBytes = pngBytes.clone();
        caption = limit(caption, parseMode);
    }

    /** 防止排队等待事务提交期间图片字节被改写。 */
    @Override
    public byte[] pngBytes() {
        return pngBytes.clone();
    }

    /** 日志不得输出配文和回调参数。 */
    @Override
    public String toString() {
        return "TelegramPhoto[redacted]";
    }

    /** 超长的 HTML 仅保留可见文字，避免截断标签、转义实体或 UTF-16 代理对。 */
    static String limit(String text, @Nullable String mode) {
        if (text.codePointCount(0, text.length()) <= LIMIT) {
            return text;
        }
        boolean html = "HTML".equals(mode);
        String plain = html ? text.replaceAll("<[^>]*>", "") : text;
        if (plain.codePointCount(0, plain.length()) <= LIMIT) {
            return plain;
        }
        String prefix = plain.substring(0, plain.offsetByCodePoints(0, LIMIT - 1));
        if (html && prefix.lastIndexOf('&') > prefix.lastIndexOf(';')) {
            prefix = prefix.substring(0, prefix.lastIndexOf('&'));
        }
        return prefix + "…";
    }
}
