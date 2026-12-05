package com.studentunion.media.infrastructure.publicstorage;

import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.application.MediaProperties;
import com.studentunion.media.application.publicmedia.PublicStorageProperties;
import com.studentunion.media.web.publicmedia.LocalPublicMediaController;

/** 在部署方的 Bean 注册完毕后装配本地后备实现，避免组件扫描顺序决定实际使用的存储。 */
@AutoConfiguration
@EnableConfigurationProperties({PublicStorageProperties.class, MediaProperties.class})
public final class PublicStorageAutoConfiguration {

    PublicStorageAutoConfiguration(PublicStorageProperties properties, Environment environment) {
        if (environment.acceptsProfiles(Profiles.of("prod")) && properties.publicBaseUrl() == null) {
            throw new IllegalArgumentException("生产环境必须配置 app.media.public-storage.public-base-url");
        }
    }

    @Bean
    @ConditionalOnMissingBean(PublicObjectStorage.class)
    LocalPublicObjectStorage localPublicObjectStorage(PublicStorageProperties properties, MediaProperties evidence,
            @Value("${app.catalog.member-media-root:./var/private/member-gallery}") Path memberRoot) {
        if (!"local".equals(properties.provider())) {
            throw new IllegalArgumentException("所选公开存储 provider 需要注册 PublicObjectStorage Bean");
        }
        return new LocalPublicObjectStorage(properties, evidence.privateEvidenceRoot(), memberRoot);
    }

    // 本地读取能力随写适配器一起切换；云存储部署的公开地址由其独立源站或 CDN 交付。
    @Bean
    @ConditionalOnBean(LocalPublicObjectStorage.class)
    LocalPublicMediaController localPublicMediaController(LocalPublicObjectStorage storage) {
        return new LocalPublicMediaController(storage);
    }
}
