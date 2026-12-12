package com.studentunion.telegrambot.client;

import java.util.List;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 随消息发送的不可变内联键盘。
 * @param inlineKeyboard 按行组织的按钮列表，每行内保持显示顺序
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record InlineKeyboardMarkup(List<List<InlineKeyboardButton>> inlineKeyboard) {
    /** 固化行和按钮，避免复用键盘时修改其他操作者已创建的回调。 */
    public InlineKeyboardMarkup {
        inlineKeyboard = inlineKeyboard.stream().map(List::copyOf).toList();
    }
}
