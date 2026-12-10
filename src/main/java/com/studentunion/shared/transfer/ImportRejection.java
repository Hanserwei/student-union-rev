package com.studentunion.shared.transfer;

/**
 * 流式错误回执的一项，业务原因须使用不含内部诊断信息的中文文案。
 * @param row 被拒绝的原始输入及其文件位置
 * @param reason 可供管理员修正数据的原因
 */
public record ImportRejection(ImportRow row, String reason) {}
