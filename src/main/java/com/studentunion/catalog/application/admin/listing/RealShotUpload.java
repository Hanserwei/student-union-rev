package com.studentunion.catalog.application.admin.listing;

import java.io.InputStream;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.profile.MediaType;

/**
 * 一次会员实拍上传，输入流由调用方在同步写入结束后关闭。
 *
 * @param type 已声明的图片或视频类型，写入时仍需核验文件格式
 * @param sortOrder 展示序号，省略时追加到同档案实拍末尾
 * @param original 会员实拍原件的输入流
 * @param thumbnail 可选缩略图输入流，省略时为空
 */
public record RealShotUpload(
        MediaType type,
        @Nullable Integer sortOrder,
        InputStream original,
        @Nullable InputStream thumbnail) {}
