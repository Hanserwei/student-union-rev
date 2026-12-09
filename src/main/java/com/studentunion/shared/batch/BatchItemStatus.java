package com.studentunion.shared.batch;

import io.swagger.v3.oas.annotations.media.Schema;

/** 单项目标的最终处理结果。 */
@Schema(enumAsRef = true)
public enum BatchItemStatus {
    /** 单条业务事务已成功提交。 */
    SUCCEEDED,
    /** 单项操作失败，调用方可按错误码处理。 */
    FAILED
}
