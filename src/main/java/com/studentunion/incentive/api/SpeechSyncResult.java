package com.studentunion.incentive.api;

/** 区分已包含本次累计数的快照与业务跳过，只有前两类可推进确认进度。 */
public enum SpeechSyncResult {
    /** 本次写入成功。 */
    APPLIED,
    /** 相同来源的相同或较高版本已写入。 */
    COVERED,
    /** 更新的其他来源快照拥有优先权。 */
    SUPERSEDED,
    /** 尚无有效站内绑定，日结时再核对。 */
    UNBOUND,
    /** 历史榜已冻结。 */
    CLOSED
}
