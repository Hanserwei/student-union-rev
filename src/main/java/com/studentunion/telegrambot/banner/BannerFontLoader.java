package com.studentunion.telegrambot.banner;

import java.awt.AWTError;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** 启动时完成字体解析，渲染线程只派生字号，不修改进程的全局字体表。 */
@Component
public final class BannerFontLoader {
    private static final Logger log = LoggerFactory.getLogger(BannerFontLoader.class);
    private static final List<String> FAMILIES = List.of("Noto Sans CJK SC", "Noto Sans SC", "Source Han Sans SC",
            "WenQuanYi Micro Hei", "PingFang SC", "Microsoft YaHei");

    private final Font font;

    /** 系统镜像缺少字体或 fontconfig 时仍允许应用启动，绘制失败由发送层降级。 */
    public BannerFontLoader(BannerProperties properties) {
        font = properties.enabled() ? resolve(properties.fontPath()) : new Font(Font.SANS_SERIF, Font.PLAIN, 1);
    }

    Font font() {
        return font;
    }

    private static Font resolve(@Nullable String path) {
        Font fallback = new Font(Font.SANS_SERIF, Font.PLAIN, 1);
        try {
            if (path != null && !path.isBlank()) {
                try {
                    Font custom = Font.createFont(Font.TRUETYPE_FONT, Path.of(path).toFile());
                    if (custom.canDisplay('营')) {
                        return selected(custom);
                    }
                } catch (IOException | FontFormatException | RuntimeException invalid) {
                    log.warn("Telegram 头图无法读取指定字体，将探测系统字体，异常类型 {}", invalid.getClass().getSimpleName());
                }
            }
            Set<String> installed = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getAvailableFontFamilyNames(Locale.ROOT));
            for (String name : FAMILIES) {
                if (installed.contains(name)) {
                    Font candidate = new Font(name, Font.PLAIN, 1);
                    if (candidate.canDisplay('营')) {
                        return selected(candidate);
                    }
                }
            }
            if (fallback.canDisplay('营')) {
                return selected(fallback);
            }
        } catch (RuntimeException | LinkageError | InternalError | AWTError unavailable) {
            // 极简容器中 JDK 初始化本地字体库也可能失败，不能阻塞整个 Bot。
            log.warn("Telegram 头图字体环境不可用，异常类型 {}", unavailable.getClass().getSimpleName());
        }
        log.warn("Telegram 头图缺少中文字体，回退 SansSerif。请安装 Noto Sans CJK SC 或配置 app.telegram-bot.banner.font-path");
        return fallback;
    }

    private static Font selected(Font font) {
        log.info("Telegram 头图已选择支持中文的字体 {}", font.getFontName(Locale.ROOT));
        return font;
    }
}
