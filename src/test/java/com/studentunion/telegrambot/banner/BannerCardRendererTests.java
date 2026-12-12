package com.studentunion.telegrambot.banner;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("运营工作台 PNG 渲染")
class BannerCardRendererTests {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T02:03:04Z"), ZoneOffset.UTC);

    @Test
    @DisplayName("未配置字体仍能以默认开关生成可解码的 1200 × 460 图片")
    void rendersPng() throws IOException {
        BannerProperties defaults = new Binder(new MapConfigurationPropertySource(Map.of()))
                .bindOrCreate("app.telegram-bot.banner", BannerProperties.class);
        assertThat(defaults.enabled()).isTrue();
        var renderer = new BannerCardRenderer(new BannerFontLoader(defaults), CLOCK);

        byte[] png = renderer.render(panel(42));

        assertThat(png).startsWith(0x89, 0x50, 0x4E, 0x47, 13, 10, 26, 10);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(image.getWidth()).isEqualTo(1200);
        assertThat(image.getHeight()).isEqualTo(460);
        assertThat(image.getColorModel().hasAlpha()).isTrue();
    }

    @Test
    @DisplayName("挂载字体缺失时回退，计数变化会更新画面")
    void fallsBackOnMissingFont() {
        var loader = new BannerFontLoader(new BannerProperties(true, "/missing/中文字体.otf"));
        var renderer = new BannerCardRenderer(loader, CLOCK);

        assertThat(renderer.render(panel(0))).isNotEmpty().isNotEqualTo(renderer.render(panel(1)));
    }

    @Test
    @DisplayName("指标拒绝自由文本")
    void rejectsFreeText() {
        assertThatThrownBy(() -> new BannerMetric("状态", "任意操作原因", BannerTone.INFO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static BannerSpec panel(long count) {
        return new BannerSpec("运营工作台", "全站", "管理员 · 待办与系统健康", BannerTone.INFO,
                List.of(BannerMetric.pending("待审报告", count), BannerMetric.pending("待核验档案", 3),
                        new BannerMetric("系统健康", "正常", BannerTone.GOOD),
                        new BannerMetric("活跃竞拍", 6, BannerTone.INFO)));
    }
}
