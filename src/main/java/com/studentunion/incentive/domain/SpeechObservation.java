package com.studentunion.incentive.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import com.studentunion.shared.error.BusinessException;

/**
 * 可信来源的 UTC 日累计读数；采样可以在该日过后补录。
 * @param date 累计发言归属的 UTC 日期
 * @param count 非负累计条数
 * @param sampledAt 源系统采样时刻，相同或更早采样不能覆盖既有快照
 */
public record SpeechObservation(LocalDate date, int count, Instant sampledAt) {
    /**
     * 供单条同步与整批导入复用时间边界。
     * @throws BusinessException 计数为负或采样不在统计日起点与当前时刻之间
     */
    public void validate(Instant now) {
        if (count < 0 || sampledAt.isBefore(date.atStartOfDay(ZoneOffset.UTC).toInstant()) || sampledAt.isAfter(now)) {
            throw new BusinessException("发言统计须使用非负的累计数和已经到达的统计时间");
        }
    }
}
