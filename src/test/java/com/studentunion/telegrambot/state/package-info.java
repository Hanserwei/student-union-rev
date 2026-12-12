/** 验证 Bot 内部交互和后台任务的状态端口，时间边界统一使用 UTC，外部调用不跨越数据库锁。 */
@org.jspecify.annotations.NullMarked
package com.studentunion.telegrambot.state;
