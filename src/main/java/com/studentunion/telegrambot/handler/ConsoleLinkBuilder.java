package com.studentunion.telegrambot.handler;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import com.studentunion.telegrambot.config.TelegramBotProperties;

/** 所有跳转均以部署方指定的管理台为根，避免将用户提供的地址直接放入按钮。 */
@Component
public final class ConsoleLinkBuilder {
    private final Optional<URI> base;

    /** 基址留空时让处理器省略跳转按钮。 */
    public ConsoleLinkBuilder(TelegramBotProperties properties) {
        base = Optional.of(properties.consoleBaseUrl()).filter(value -> !value.isBlank()).map(URI::create);
    }

    /**
     * 按独立路径段编码并保留部署子目录，未配置管理台时返回空。
     * @throws IllegalArgumentException 路径段尝试跨越目录
     */
    public Optional<String> link(String... segments) {
        return base.map(uri -> {
            UriComponentsBuilder builder = UriComponentsBuilder.fromUri(uri);
            for (String segment : segments) {
                if (".".equals(segment) || "..".equals(segment)) {
                    throw new IllegalArgumentException("管理台链接不允许相对目录");
                }
                builder.pathSegment(UriUtils.encodePathSegment(segment, StandardCharsets.UTF_8));
            }
            return builder.build(true).toUriString();
        });
    }
}
