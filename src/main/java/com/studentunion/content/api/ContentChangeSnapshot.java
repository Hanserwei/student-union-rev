package com.studentunion.content.api;

import java.util.UUID;

/**
 * 稿件状态变更成功后的回执，版本取自仓储保存结果。
 *
 * @param id 本次变更的稿件标识
 * @param version 保存后的聚合版本，供下一次条件写入使用
 */
public record ContentChangeSnapshot(UUID id, long version) {}
