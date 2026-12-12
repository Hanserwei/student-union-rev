package com.studentunion.telegrambot.banner;

import java.util.Objects;

/**
 * 头图指标只接受数字与有限状态词，避免把操作理由或会员资料误作数值发送。
 * @param label 固定的业务指标名
 * @param value 十进制整数或预定义状态
 * @param tone 指标色条所表达的业务状态
 */
public record BannerMetric(String label, String value, BannerTone tone) {
    /** @throws IllegalArgumentException 指标值不在允许范围内 */
    public BannerMetric {
        if (label.isBlank() || !value.matches("-?[0-9]+|正常|启用|停用|未知")) {
            throw new IllegalArgumentException("头图指标须为统计数或预定义状态");
        }
        Objects.requireNonNull(tone);
    }

    /** 直接接受账本大整数，不通过浮点数转换。 */
    public BannerMetric(String label, Number value, BannerTone tone) {
        this(label, value.toString(), tone);
    }

    /** 待办清零时显示正常颜色。 */
    public static BannerMetric pending(String label, long count) {
        return new BannerMetric(label, count, count == 0 ? BannerTone.GOOD : BannerTone.PENDING);
    }

    /** 异常数量只有在非零时才需要警示。 */
    public static BannerMetric failures(String label, long count) {
        return new BannerMetric(label, count, count == 0 ? BannerTone.GOOD : BannerTone.ERROR);
    }
}
