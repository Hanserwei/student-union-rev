package com.studentunion.content.application.admin.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.PublishStatus;

/**
 * 问答草稿与已发布版本共用此编辑投影。
 *
 * @param id 问答的稳定标识，用于定位该条内容
 * @param cityCode 稿件归属的站点代码，空值表示面向全部城市
 * @param question 公开问答列表展示的问题文本
 * @param answer 官方解答的 CommonMark 正文，链接及图片须使用 HTTPS
 * @param category 问答的检索与展示分类，空字符串表示未分类
 * @param keywords 用于检索该问题与解答的词条，空列表表示未设置关键词
 * @param sortOrder 展示顺序，从零开始，较小值在前
 * @param publishStatus 稿件当前处于草稿、已发布或已下架的状态
 * @param updatedAt 问答内容最近一次修订的 UTC 时刻
 * @param version 此稿件的聚合版本，后续条件写入需回传此值
 */
public record AdminFaq(
        UUID id,
        @Nullable String cityCode,
        String question,
        String answer,
        String category,
        List<String> keywords,
        int sortOrder,
        PublishStatus publishStatus,
        Instant updatedAt,
        long version) {
}
