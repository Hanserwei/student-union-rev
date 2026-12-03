package com.studentunion.shared.error;

/**
 * 当前资源状态与请求的业务前置条件冲突，对应 HTTP 409。
 * 应用层可用于表达已识别的乐观锁、幂等或重复提交冲突。
 */
public final class ConflictException extends DomainException {

    /**
     * 创建状态冲突异常，提示调用方依据最新状态处理冲突。
     *
     * @param detail 可安全公开的冲突原因
     * @throws NullPointerException 原因为空
     */
    public ConflictException(String detail) {
        super(ErrorCode.CONFLICT, detail);
    }
}
