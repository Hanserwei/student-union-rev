package com.studentunion.shared.transfer.job;

/** 持久化任务生命周期。取消或失败时已提交的导入批次仍保留。 */
public enum TransferStatus {
    PENDING, RUNNING, SUCCEEDED, FAILED, CANCELLED;

    /** 仅等待和运行中的任务还能被人工取消。 */
    public boolean active() {
        return this == PENDING || this == RUNNING;
    }
}
