package com.studentunion.incentive.api;

import java.time.LocalDate;
import java.util.Set;

/** 日榜采集方的收尾契约。激励模块只依赖此接口，不读取任何来源的私有表。 */
public interface SpeechDaySource {
    /** 返回尚未完成收尾的历史日期，覆盖小时采样前停机的空榜。 */
    Set<LocalDate> outstandingBefore(LocalDate today);

    /**
     * 在日结排他锁和同一事务内复核当日全部来源的归属和最终计数。已关闭日仅归档，不再修改榜单。
     * @throws RuntimeException 采集方异常应回滚日结，留给下轮重试
     */
    void finish(LocalDate day, boolean closed);
}
