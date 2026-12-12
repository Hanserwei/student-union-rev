package com.studentunion.telegrambot.banner;

import java.util.List;
import java.util.Objects;

/**
 * 头图绘制前冻结的只读快照。各模块使用固定文案，身份仅展示角色，不得传入自由文本。
 * @param title 运营模块名称
 * @param scope 全站、授权范围或已校验的城市代码
 * @param summary 不含个人信息的角色或状态摘要
 * @param tone 模块主题色
 * @param metrics 按展示顺序排列的三至四项指标
 */
public record BannerSpec(String title, String scope, String summary, BannerTone tone, List<BannerMetric> metrics) {
    /** @throws IllegalArgumentException 标题或范围为空、指标数量与布局不符 */
    public BannerSpec {
        metrics = List.copyOf(metrics);
        if (title.isBlank() || scope.isBlank() || summary.isBlank() || metrics.size() < 3 || metrics.size() > 4) {
            throw new IllegalArgumentException("头图须有模块、范围、摘要及三至四项指标");
        }
        Objects.requireNonNull(tone);
    }
}
