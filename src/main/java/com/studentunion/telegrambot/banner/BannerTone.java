package com.studentunion.telegrambot.banner;

import java.awt.Color;

/** 头图的业务语义色，同一状态在不同工作台保持一致。 */
public enum BannerTone {
    /** 正常或已完成。 */
    GOOD(0x10B981),
    /** 尚待人工处理。 */
    PENDING(0xF59E0B),
    /** 故障或停用。 */
    ERROR(0xF43F5E),
    /** 中性的数量和范围。 */
    INFO(0x38BDF8),
    /** 会员与内容中心的模块标识。 */
    INDIGO(0xA5B4FC);

    private final Color color;

    BannerTone(int rgb) {
        color = new Color(rgb);
    }

    Color color() {
        return color;
    }
}
