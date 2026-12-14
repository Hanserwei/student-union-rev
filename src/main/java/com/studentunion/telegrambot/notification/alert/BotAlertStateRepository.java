package com.studentunion.telegrambot.notification.alert;

import java.time.Duration;
import java.util.Optional;

/** 跨实例协调相同健康告警的通知与恢复。 */
public interface BotAlertStateRepository {
    /** 采样前读取最近代次，已恢复也须保留。仅从未出现的监控项返回空。 */
    Optional<BotAlertState> snapshot(String key);

    /**
     * 仅在采样前读取的代次仍然有效且满足通知条件时领取租约。
     * @param alert 本轮采样得到的异常
     * @param previous 采样开始前的状态，首次出现时为空
     * @return 认领成功时返回新代次。竞争失败或仍在冷却时放弃样本，等待下一轮重新采样
     */
    Optional<BotAlertClaim> claim(BotAlert alert, Optional<BotAlertState> previous);

    /** 仅可恢复读取时仍活跃的代次，成功时推进版本并返回 true。 */
    boolean resolve(BotAlertState previous);

    /** 只续期当前代次，防止慢速发送期间丢失租约。 */
    boolean renew(BotAlertClaim claim);

    /** 首次成功才开始跨轮冷却，每个收件人独立确认。 */
    void delivered(BotAlertClaim claim, long recipient);

    /** 存在失败或没有目标时短暂退避，全部成功时释放租约。 */
    void complete(BotAlertClaim claim, Duration retryAfter);
}
