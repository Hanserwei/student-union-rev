/**
 * Telegram Bot 是独立的集成入口。根包提供身份、只读契约和领域事件，
 * 各模块的 api 命名接口提供受限运营端口。传输、交互状态和处理器 SPI 均留在本模块内。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Telegram Bot", allowedDependencies = {
        "shared",
        "region", "region :: api",
        "catalog", "catalog :: api",
        "content", "content :: api",
        "media", "media :: api",
        "identity", "identity :: api",
        "report", "report :: api",
        "incentive", "incentive :: api",
        "auction", "auction :: api"
})
package com.studentunion.telegrambot;
