package com.studentunion.catalog.application.admin.tag;

import java.util.UUID;

/**
 * 编辑成功后用于发起下一次命令的标识和版本。
 *
 * @param id 本次保存的标签或分组标识，对应所调用的字典写入口
 * @param version 当前聚合的持久化版本，客户端修订同一对象时以此值校验并发更新
 */
public record TagWriteResult(UUID id, long version) {}
