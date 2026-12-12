package com.studentunion.telegrambot.config;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.telegrambot.client.RestClientTelegramApiClient;
import com.studentunion.telegrambot.client.TelegramApiClient;

/** 独立装配出站 API。禁止跟随重定向，读取超时给服务端长轮询预留网络余量。 */
@Configuration(proxyBeanMethods = false)
class TelegramBotConfig {
    @Bean
    @ConditionalOnMissingBean(TelegramApiClient.class)
    TelegramApiClient telegramApiClient(TelegramBotProperties properties, JsonMapper json) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(properties.polling().timeout().plusSeconds(10));
        RestClient client = RestClient.builder().requestFactory(factory).baseUrl(properties.apiBaseUrl()).build();
        return new RestClientTelegramApiClient(client, json, properties);
    }
}
