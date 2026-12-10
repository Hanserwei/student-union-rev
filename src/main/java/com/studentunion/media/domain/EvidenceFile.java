package com.studentunion.media.domain;

/**
 * 已检查的私有凭证原件，尺寸、长度与摘要均来自同一份有界输入。
 *
 * @param objectKey 服务端生成的私有原件键
 * @param image 从实际图片解析的格式与像素尺寸
 * @param sizeBytes 原件的准确字节数
 * @param sha256 原件内容的 SHA-256 指纹
 */
public record EvidenceFile(
        String objectKey,
        ImageMetadata image,
        long sizeBytes,
        String sha256) {}
