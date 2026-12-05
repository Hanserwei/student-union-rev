package com.studentunion.identity.persistence;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static com.studentunion.shared.web.testsupport.CsrfTestTokens.COOKIE_NAME;
import static com.studentunion.shared.web.testsupport.CsrfTestTokens.HEADER_NAME;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"dev", "test"})
@DisplayName("共享浏览器中的账号切换")
class AccountSwitchPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired JsonMapper json;

    @Test
    @DisplayName("持有已绑定会员会话时注册新账号，本人接口只返回新会员和未绑定状态")
    void registrationReplacesBoundSession() throws Exception {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        try (HttpClient browser = HttpClient.newBuilder().cookieHandler(cookies).build()) {
            UUID first = register(browser, cookies, "FirstMember");
            jdbc.sql("""
                    INSERT INTO external_identity(id,user_id,provider,external_user_id,external_display_name,verified_at)
                    VALUES (?,?,'TELEGRAM','123456','测试会员',now())
                    """).params(UUID.randomUUID(), first).update();
            JsonNode before = me(browser);
            assertThat(before.required("userId").asString()).isEqualTo(first.toString());
            assertThat(before.required("telegram").required("bound").asBoolean()).isTrue();

            UUID second = register(browser, cookies, "SecondMember");
            JsonNode after = me(browser);

            assertThat(second).isNotEqualTo(first);
            assertThat(after.required("userId").asString()).isEqualTo(second.toString());
            assertThat(after.required("telegram").required("bound").asBoolean()).isFalse();
        }
    }

    private UUID register(HttpClient browser, CookieManager cookies, String username) throws Exception {
        HttpResponse<Void> ping = browser.send(request("/public/ping").GET().build(), HttpResponse.BodyHandlers.discarding());
        assertThat(ping.statusCode()).isEqualTo(200);
        String csrf = cookies.getCookieStore().getCookies().stream().filter(cookie -> COOKIE_NAME.equals(cookie.getName()))
                .map(HttpCookie::getValue).findFirst().orElseThrow();
        String body = """
                {"username":"%s","password":"Example123","confirmPassword":"Example123"}
                """.formatted(username);
        HttpRequest register = request("/public/auth/register").header("Content-Type", "application/json")
                .header(HEADER_NAME, csrf).POST(HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<String> response = browser.send(register, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(201);
        return UUID.fromString(json.readTree(response.body()).required("userId").asString());
    }

    private JsonNode me(HttpClient browser) throws Exception {
        HttpResponse<String> response = browser.send(request("/me").GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path));
    }
}
