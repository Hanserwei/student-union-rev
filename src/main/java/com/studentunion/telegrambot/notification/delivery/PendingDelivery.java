package com.studentunion.telegrambot.notification.delivery;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.telegrambot.client.TelegramText;

/**
 * 单个收件人的在途投递，禁止将卡片和账号记入日志。
 * @param id 任务标识
 * @param claimId 每次领取独立生成的代次，迟到的确认不得覆盖新一轮发送
 * @param eventType 原事件全限定类名，区分升级前缺少业务标识的任务
 * @param eventId 原事件标识，公告使用该标识校验发布批次
 * @param chatId 私聊用户或已配置的频道
 * @param city 待审核对象所属城市，管理提醒和频道播报为空
 * @param announcementId 预约或即时公告的标识，其他消息为空
 * @param auctionId 上架场次标识，其他消息和升级前的任务为空
 * @param card 已裁剪的纯文本及控制台按钮
 * @param attempts 含本轮预占的远端尝试次数，未出站时释放本次额度
 */
record PendingDelivery(UUID id, UUID claimId, String eventType, UUID eventId, long chatId, @Nullable CityCode city,
        @Nullable UUID announcementId, @Nullable UUID auctionId, TelegramText card, int attempts) {
    @Override
    public String toString() {
        return "PendingDelivery[" + id + "]";
    }
}
