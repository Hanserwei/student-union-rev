package com.studentunion.telegrambot.client;

/**
 * 仅识别 Telegram 照片消息类型，不接收素材下载凭据。
 * @param width 图片宽度，单位为像素
 * @param height 图片高度，单位为像素
 */
public record TelegramPhotoSize(int width, int height) {}
