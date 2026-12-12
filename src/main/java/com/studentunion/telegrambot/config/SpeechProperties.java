package com.studentunion.telegrambot.config;

import java.time.Duration;
import java.util.Set;

import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 群发言采集和增量同步的扩展配置。
 * @param enabled 是否启动采集，默认关闭
 * @param groupIds 允许采集的群标识，默认不允许任何群
 * @param syncInterval 同步累计快照的间隔，默认一小时
 * @param batchSize 单次读取的待同步快照上限，默认 500
 */
public record SpeechProperties(@DefaultValue("false") boolean enabled, @DefaultValue Set<Long> groupIds,
        @DefaultValue("1h") Duration syncInterval, @DefaultValue("500") int batchSize) {
    /** @throws IllegalArgumentException 同步间隔或批量非正 */
    public SpeechProperties {
        groupIds = Set.copyOf(groupIds);
        if (!syncInterval.isPositive() || batchSize < 1) {
            throw new IllegalArgumentException("发言同步间隔与批量必须为正");
        }
    }
}
