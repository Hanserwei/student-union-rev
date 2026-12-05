package com.studentunion.identity.persistence;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.identity.application.auth.AuthService;
import com.studentunion.identity.application.auth.Registration;
import com.studentunion.identity.application.auth.SignedIn;
import com.studentunion.identity.application.profile.AccountQueries;
import com.studentunion.identity.application.profile.ProfileMaintenance;
import com.studentunion.identity.application.session.ClientContext;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(properties = "app.identity.telegram.bot-token=integration-test-fixture")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("本人昵称、固定登录名和头像的事务边界")
class ProfileMaintenancePersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    private static final ClientContext CLIENT = new ClientContext("127.0.0.1", null);
    private static final String PHOTO = "https://t.me/i/userpic/example.jpg";
    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    @Autowired Clock clock;
    @Autowired SessionService sessions;
    @Autowired ProfileMaintenance profiles;
    @Autowired UserProfileLookup authors;
    @Autowired AccountQueries accounts;

    @Test
    @DisplayName("已登录会员向用户名提交修改请求得到 404，仍使用注册时的用户名登录")
    void usernameIsImmutable() throws Exception {
        SignedIn member = register("PermanentName");
        Cookie token = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");

        mvc.perform(patch("/api/v1/me/username").cookie(new Cookie("SU_SESSION", member.sessionToken()), token)
                        .header(CsrfTestTokens.HEADER_NAME, token.getValue()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"OtherName\"}"))
                .andExpect(status().isNotFound());

        UUID owner = member.user().userId();
        assertThat(accounts.me(owner).username()).isEqualTo("PermanentName");
        assertThat(auth.login("PermanentName", "sample123", CLIENT).user().userId()).isEqualTo(owner);
        assertThatThrownBy(() -> auth.login("OtherName", "sample123", CLIENT)).isInstanceOf(BadCredentialsException.class);
    }

    @Test
    @DisplayName("新昵称出现在本人资料和公开作者投影，掩码保留首个完整 Unicode 码点")
    void publishesOwnDisplayName() {
        SignedIn owner = register("NamedAuthor");
        UUID id = owner.user().userId();

        profiles.changeDisplayName(id, "　🌙看星人　");

        assertThat(accounts.me(id).displayName()).isEqualTo("🌙看星人");
        PublicAuthorSummary author = authors.findPublicAuthors(List.of(id)).get(id);
        assertThat(author.displayName()).isEqualTo("🌙看星人");
        assertThat(author.maskedDisplayName()).isEqualTo("🌙***");
        assertThat(sessions.resolve(owner.sessionToken())).isPresent();
        assertThat(auth.login("NamedAuthor", "sample123", CLIENT).user().userId()).isEqualTo(id);
    }

    @Test
    @DisplayName("同名会员各自可修改公开昵称")
    void duplicateDisplayNamesAreIndependent() {
        UUID first = register("FirstNamesake").user().userId();
        UUID second = register("SecondNamesake").user().userId();
        profiles.changeDisplayName(first, "同学");
        profiles.changeDisplayName(second, "同学");
        assertThat(accounts.me(first).displayName()).isEqualTo(accounts.me(second).displayName());

        profiles.changeDisplayName(first, "新昵称");

        assertThat(accounts.me(second).displayName()).isEqualTo("同学");
    }

    @Test
    @DisplayName("同步绑定头像更新本人和公开作者投影")
    void adoptsVerifiedPhoto() throws Exception {
        UUID owner = register("PhotoSync").user().userId();
        auth.bindTelegram(owner, SignedTelegramFixture.callback("71234", clock.instant().getEpochSecond(), PHOTO));

        profiles.useTelegramAvatar(owner);

        assertThat(accounts.me(owner).avatarUrl()).isEqualTo(PHOTO);
        assertThat(Objects.requireNonNull(authors.findPublicAuthors(List.of(owner)).get(owner).avatarUrl()).value())
                .isEqualTo(PHOTO);
    }

    @Test
    @DisplayName("不含头像的更新授权使快照缺图，迟到签名无法恢复已删除照片")
    void newerLoginRemovesOnlySnapshot() throws Exception {
        UUID owner = register("PhotoRemoved").user().userId();
        long now = clock.instant().getEpochSecond();
        auth.bindTelegram(owner, SignedTelegramFixture.callback("72345", now - 60, PHOTO));
        profiles.useTelegramAvatar(owner);

        auth.telegramLogin(SignedTelegramFixture.callback("72345", now, null), CLIENT);
        auth.telegramLogin(SignedTelegramFixture.callback("72345", now - 30, PHOTO), CLIENT);

        assertThat(accounts.me(owner).telegram().avatarUrl()).isNull();
        assertThatThrownBy(() -> profiles.useTelegramAvatar(owner)).isInstanceOf(ConflictException.class);
        assertThat(accounts.me(owner).avatarUrl()).isEqualTo(PHOTO);
    }

    @Test
    @DisplayName("其他会员的绑定照片不能用于当前未绑定账号")
    void requiresOwnBinding() throws Exception {
        UUID other = register("HasPhoto").user().userId();
        auth.bindTelegram(other, SignedTelegramFixture.callback("73456", clock.instant().getEpochSecond(), PHOTO));
        UUID owner = register("WithoutPhoto").user().userId();

        assertThatThrownBy(() -> profiles.useTelegramAvatar(owner)).isInstanceOf(ConflictException.class);
        assertThat(accounts.me(owner).avatarUrl()).isNull();
    }

    private SignedIn register(String username) {
        return auth.register(new Registration(username, "sample123", "sample123", null, null, null), CLIENT);
    }
}
