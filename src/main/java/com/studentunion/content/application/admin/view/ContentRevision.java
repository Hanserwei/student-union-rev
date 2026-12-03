package com.studentunion.content.application.admin.view;

import java.util.UUID;

/** 成功提交后的稿件标识与新版本，用于后续条件写入。 */
public record ContentRevision(UUID id, long version) {
}
