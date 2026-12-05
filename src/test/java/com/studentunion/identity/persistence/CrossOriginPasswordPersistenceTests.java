package com.studentunion.identity.persistence;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static com.studentunion.shared.web.testsupport.CsrfTestTokens.HEADER_NAME;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.cors.allowed-origins[0]=https://admin.example.org")
@ActiveProfiles({"dev", "test"})
@DisplayName("跨子域真实会话的密码维护")
class CrossOriginPasswordPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    @LocalServerPort int port;

    @Test
    @DisplayName("注册后多次恢复同一会话，已获取的跨域 CSRF 值仍与浏览器持有的 Cookie 配对")
    void maintainsTokenAcrossAuthenticatedReads() throws Exception {
        try (HttpClient browser = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build()) {
            String guestToken = handshake(browser);
            assertThat(post(browser, "/public/auth/register", guestToken, """
                    {"username":"BrowserUser","password":"FirstPwd123","confirmPassword":"FirstPwd123"}
                    """)).isEqualTo(201);

            // 注册会清除游客令牌。获取登录后的新令牌，再模拟页面并行加载个人资料后提交表单。
            String memberToken = handshake(browser);
            assertThat(memberToken).isNotEqualTo(guestToken);
            assertThat(browser.send(request("/me").GET().build(), HttpResponse.BodyHandlers.discarding()).statusCode())
                    .isEqualTo(200);
            assertThat(handshake(browser)).isEqualTo(memberToken);
            assertThat(post(browser, "/me/password", memberToken, """
                    {"currentPassword":"FirstPwd123","newPassword":"SecondPwd456","confirmNewPassword":"SecondPwd456"}
                    """)).isEqualTo(204);
        }
    }

    private String handshake(HttpClient browser) throws Exception {
        HttpResponse<Void> ping = browser.send(request("/public/ping").GET().build(), HttpResponse.BodyHandlers.discarding());
        assertThat(ping.statusCode()).isEqualTo(200);
        return ping.headers().firstValue(HEADER_NAME).orElseThrow();
    }

    private int post(HttpClient browser, String path, String token, String json) throws Exception {
        HttpRequest command = request(path).header("Content-Type", "application/json").header(HEADER_NAME, token)
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build();
        return browser.send(command, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                .header("Origin", "https://admin.example.org");
    }
}
