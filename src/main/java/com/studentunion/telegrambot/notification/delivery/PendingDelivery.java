package com.studentunion.telegrambot.notification.delivery;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.telegrambot.client.TelegramText;

/**
 * 单个收件人的在途投递，禁止将卡片和账号记入日志。
 * @param id 任务标识
 * @param eventId 原事件标识，公告使用该标识校验发布批次
 * @param chatId 私聊用户或已配置的频道
 * @param city 待审核对象所属城市，管理提醒和频道播报为空
 * @param announcementId 预约或即时公告的标识，其他消息为空
 * @param card 已裁剪的纯文本及控制台按钮
 * @param attempts 本轮已计入的尝试次数，从一开始
 */
record PendingDelivery(UUID id, UUID eventId, long chatId, @Nullable CityCode city, @Nullable UUID announcementId,
        TelegramText card, int attempts) {
    @Override
    public String toString() {
        return "PendingDelivery[" + id + "]";
    }
}
