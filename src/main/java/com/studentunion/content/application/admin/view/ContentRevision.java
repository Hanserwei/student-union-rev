package com.studentunion.content.application.admin.view;

import java.util.UUID;

/**
 * 成功提交后的稿件标识与新版本，用于后续条件写入。
 *
 * @param id 该稿件在编辑、发布和详情查询中使用的稳定标识
 * @param version 保存后返回的聚合版本，客户端下一次编辑或状态变更时回传
 */
public record ContentRevision(UUID id, long version) {
}
