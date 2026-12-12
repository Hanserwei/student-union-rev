package com.studentunion.telegrambot.banner;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import javax.imageio.ImageIO;

import org.springframework.stereotype.Component;

/** 纯内存绘制私聊头图。每次请求独占画布和图形上下文，虚拟线程间只共享不可变字体和时钟。 */
@Component
public final class BannerCardRenderer {
    private static final int WIDTH = 1200;
    private static final int HEIGHT = 460;
    private static final int MARGIN = 48;
    private static final int GAP = 18;
    private static final Color PAPER = new Color(0xF8FAFC);
    private static final Color MUTED = new Color(0xCBD5E1);
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("HH:mm 'UTC'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    private final Font font;
    private final Clock clock;

    /** 注入统一时钟，避免容器时区改变图片中的刷新时间。 */
    public BannerCardRenderer(BannerFontLoader fonts, Clock clock) {
        this.font = fonts.font();
        this.clock = clock;
    }

    /**
     * 输出 1200 × 460 的 ARGB PNG，图中没有指向原始业务对象的链接。
     * @throws UncheckedIOException PNG 编码失败
     */
    public byte[] render(BannerSpec spec) {
        var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            background(g);
            header(g, spec);
            int count = spec.metrics().size();
            int width = (WIDTH - 2 * MARGIN - GAP * (count - 1)) / count;
            for (int i = 0; i < count; i++) {
                tile(g, spec.metrics().get(i), MARGIN + i * (width + GAP), width);
            }
            footer(g, spec);
        } finally {
            g.dispose();
        }
        var bytes = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(image, "png", bytes)) {
                throw new IOException("JDK 缺少 PNG 编码器");
            }
            return bytes.toByteArray();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void background(Graphics2D g) {
        g.setPaint(new GradientPaint(0, 0, new Color(0x0F172A), 0, HEIGHT, new Color(0x1E293B)));
        g.fillRect(0, 0, WIDTH, HEIGHT);
        glow(g, 950, 160, new Color(99, 102, 241, 65));
        glow(g, 1160, 152, new Color(251, 113, 133, 66));
        g.setColor(new Color(255, 255, 255, 15));
        g.setStroke(new BasicStroke(2));
        for (int r = 218; r <= 290; r += 36) {
            g.drawOval(1050 - r, -168 - r, r * 2, r * 2);
        }
    }

    private static void glow(Graphics2D g, int x, int radius, Color color) {
        g.setPaint(new RadialGradientPaint(x, -55, radius, new float[]{0, 1},
                new Color[]{color, new Color(color.getRGB() & 0xFFFFFF, true)}));
        g.fillRect(x - radius, 0, 2 * radius, radius);
    }

    private void header(Graphics2D g, BannerSpec spec) {
        Color accent = spec.tone().color();
        g.setFont(font.deriveFont(Font.BOLD, 32f));
        int width = g.getFontMetrics().stringWidth(spec.title()) + 100;
        g.setColor(new Color(accent.getRGB() & 0xFFFFFF | 0x25000000, true));
        g.fillRoundRect(MARGIN, 35, width, 66, 66, 66);
        g.setColor(accent);
        for (int i = 0; i < 3; i++) {
            g.fillRoundRect(74 + i * 11, 67 - i * 8, 7, 15 + i * 8, 6, 6);
        }
        g.setColor(PAPER);
        g.drawString(spec.title(), 119, 80);
        g.setFont(font.deriveFont(Font.PLAIN, 27f));
        String time = UTC.format(clock.instant());
        int divider = WIDTH - MARGIN - g.getFontMetrics().stringWidth(time) - 26;
        g.drawString(time, divider + 26, 78);
        g.setColor(new Color(255, 255, 255, 72));
        g.drawLine(divider, 55, divider, 81);
        g.setColor(PAPER);
        g.drawString(spec.scope(), divider - 26 - g.getFontMetrics().stringWidth(spec.scope()), 78);
    }

    private void tile(Graphics2D g, BannerMetric metric, int x, int width) {
        g.setPaint(new GradientPaint(x, 135, new Color(255, 255, 255, 19),
                x, 345, new Color(255, 255, 255, 9)));
        g.fillRoundRect(x, 135, width, 210, 30, 30);
        g.setColor(new Color(255, 255, 255, 30));
        g.drawRoundRect(x, 135, width, 210, 30, 30);
        g.setColor(metric.tone().color());
        g.fillRoundRect(x + 26, 163, 48, 7, 7, 7);
        g.setColor(PAPER);
        String value = metric.value();
        Font digits = value.matches("-?[0-9]+") ? new Font(Font.SANS_SERIF, Font.BOLD, 68) : font;
        g.setFont(fit(g, digits, value, width - 48, 68));
        g.drawString(value, x + 24, 251);
        g.setColor(MUTED);
        g.setFont(fit(g, font, metric.label(), width - 48, 27));
        g.drawString(metric.label(), x + 26, 309);
    }

    /** 账本汇总可能超过 long，依据实际字宽缩放，保留完整数值。 */
    private static Font fit(Graphics2D g, Font base, String text, int available, int size) {
        Font bold = base.deriveFont(Font.BOLD, (float) size);
        int width = g.getFontMetrics(bold).stringWidth(text);
        return width <= available ? bold : bold.deriveFont((float) size * available / width);
    }

    private void footer(Graphics2D g, BannerSpec spec) {
        g.setColor(spec.tone().color());
        g.fillOval(MARGIN, 395, 14, 14);
        g.setColor(MUTED);
        g.setFont(font.deriveFont(Font.PLAIN, 25f));
        g.drawString(spec.summary(), MARGIN + 30, 412);
        g.setColor(new Color(255, 255, 255, 40));
        g.drawLine(MARGIN + 60 + g.getFontMetrics().stringWidth(spec.summary()), 402, WIDTH - MARGIN, 402);
    }
}
