package com.studentunion.telegrambot.state;

import java.time.Duration;
import java.util.Optional;

/** 跨实例协调相同健康告警的通知与恢复。 */
public interface BotAlertStateStore {
    /** 首次、指纹改变、复发、冷却到期或需要补投时领取独占租约。 */
    Optional<BotAlertClaim> claim(BotAlert alert);

    /** 按稳定的监控项标识读取当前未恢复的指纹，供健康检查重启后确认恢复。 */
    Optional<BotAlertClaim> findActive(String key);

    /** 将尚未恢复的同一指纹标记为已恢复，仅实际发生转换时返回 true。 */
    boolean resolve(BotAlertClaim claim);

    /** 只续期当前代次，防止慢速发送期间丢失租约。 */
    boolean renew(BotAlertClaim claim);

    /** 首次成功才开始跨轮冷却，每个收件人独立确认。 */
    void delivered(BotAlertClaim claim, long recipient);

    /** 存在失败或没有目标时短暂退避，全部成功时释放租约。 */
    void complete(BotAlertClaim claim, Duration retryAfter);
}
