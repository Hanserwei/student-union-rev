package com.studentunion.catalog.application.admin.tag;

import java.util.UUID;

/** 编辑成功后用于发起下一次命令的标识和版本。 */
public record TagWriteResult(UUID id, long version) {}
