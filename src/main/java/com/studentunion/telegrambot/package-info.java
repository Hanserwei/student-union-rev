/**
 * Telegram Bot 是独立的集成入口。只通过站内模块的公开契约执行操作，
 * 传输、交互状态和处理器 SPI 均留在本模块内。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Telegram Bot", allowedDependencies = {"shared", "region",
        "catalog", "content", "media", "identity", "report",
        "incentive", "auction"})
package com.studentunion.telegrambot;
