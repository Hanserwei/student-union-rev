package com.studentunion.identity.persistence;

import java.io.InputStream;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.ProfileAvatarUrl;
import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.identity.application.auth.AuthService;
import com.studentunion.identity.application.auth.Registration;
import com.studentunion.identity.application.auth.SignedIn;
import com.studentunion.identity.application.profile.AccountQueries;
import com.studentunion.identity.application.session.ClientContext;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
@DisplayName("本人上传与公开头像替换")
class AccountAvatarPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    @Autowired AccountQueries profiles;
    @Autowired UserProfileLookup publicProfiles;
    @Autowired JdbcClient jdbc;

    @Test
    @DisplayName("会员替换自己的头像后只有新地址可见，同时保持另一会员头像可读")
    void replacesOnlyOwnersPublicImage() throws Exception {
        SignedIn first = register("ImageOwner");
        SignedIn other = register("OtherImageOwner");
        String original = upload(first, "png");
        String otherImage = upload(other, "png");

        String replacement = upload(first, "jpg");

        assertThat(replacement).isNotEqualTo(original).doesNotContain(first.user().userId().toString());
        mvc.perform(get(original)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mvc.perform(get(replacement)).andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));
        mvc.perform(get(otherImage)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("停用会员后其公开头像链接立即失效")
    void suspensionHidesCurrentImage() throws Exception {
        SignedIn member = register("SuspendedImageOwner");
        String image = upload(member, "png");

        jdbc.sql("UPDATE user_account SET status='SUSPENDED' WHERE id=?").param(member.user().userId()).update();

        mvc.perform(get(image)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("报告和排行使用的公开作者投影能返回会员上传的站内头像")
    void sharesUploadedAvatarWithPublicAuthorProjection() throws Exception {
        SignedIn member = register("PublicImageOwner");
        String url = upload(member, "png");

        PublicAuthorSummary author = publicProfiles.findPublicAuthors(List.of(member.user().userId()))
                .get(member.user().userId());

        assertThat(author.avatarUrl()).isEqualTo(new ProfileAvatarUrl(url));
    }

    private SignedIn register(String name) {
        return auth.register(new Registration(name, "Test123abc", "Test123abc", null, null, null),
                new ClientContext("127.0.0.1", null));
    }

    private String upload(SignedIn owner, String extension) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        Cookie session = new Cookie("SU_SESSION", owner.sessionToken());
        String mime = extension.equals("jpg") ? "image/jpeg" : "image/png";
        try (InputStream input = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid." + extension))) {
            var file = new MockMultipartFile("file", "picture." + extension, mime, input);
            mvc.perform(multipart(HttpMethod.PUT, "/api/v1/me/avatar").file(file).cookie(session, csrf)
                            .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()))
                    .andExpect(status().isNoContent());
        }
        String url = Objects.requireNonNull(profiles.me(owner.user().userId()).avatarUrl());
        assertThat(url).startsWith(ProfileAvatarUrl.UPLOAD_PATH);
        return url;
    }
}
