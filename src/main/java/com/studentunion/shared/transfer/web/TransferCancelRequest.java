package com.studentunion.shared.transfer.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 取消等待或运行中的任务。
 * @param expectedVersion 最近一次读取的生命周期版本，状态已变更时返回 409
 */
record TransferCancelRequest(@NotNull @PositiveOrZero Long expectedVersion) {}
