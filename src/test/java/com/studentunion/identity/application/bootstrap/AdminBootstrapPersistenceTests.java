package com.studentunion.identity.application.bootstrap;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.application.auth.AuthService;
import com.studentunion.identity.application.session.ClientContext;
import com.studentunion.shared.domain.ActorRole;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(properties = {"app.identity.bootstrap-admin.enabled=true",
        "app.identity.bootstrap-admin.username=FirstOperator", "app.identity.bootstrap-admin.password=FirstBoot123"})
// 使用隔离的测试容器启动开发实例，覆盖真实 ApplicationRunner 的自动执行。
@ActiveProfiles("dev")
@Transactional
@DisplayName("空库首名管理员冷启动")
class AdminBootstrapPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    @Autowired AdminBootstrapRunner runner;
    @Autowired JdbcClient jdbc;
    @Autowired AuthService auth;

    @Test
    @DisplayName("启动时创建的唯一管理员可登录，重复执行保留原有凭据")
    void createsOnce() {
        UUID id = auth.login("FirstOperator", "FirstBoot123", new ClientContext("127.0.0.1", null)).user().userId();
        String original = jdbc.sql("SELECT password_hash FROM user_credential WHERE user_id=?").param(id).query(String.class).single();

        runner.run(new DefaultApplicationArguments());

        assertThat(jdbc.sql("SELECT count(*) FROM user_account").query(Integer.class).single()).isOne();
        assertThat(jdbc.sql("SELECT role FROM user_role WHERE user_id=?").param(id).query(ActorRole.class).set())
                .isEqualTo(Set.of(ActorRole.MEMBER, ActorRole.ADMIN));
        assertThat(jdbc.sql("SELECT password_hash FROM user_credential WHERE user_id=?").param(id).query(String.class).single())
                .isEqualTo(original);
    }

    @Test
    @DisplayName("只要存在其他名称的停用管理员，引导也跳过建号")
    void respectsSuspendedAdmin() {
        jdbc.sql("UPDATE user_account SET username='OldOperator', status='SUSPENDED'").update();

        runner.run(new DefaultApplicationArguments());

        assertThat(jdbc.sql("SELECT username FROM user_account").query(String.class).list()).containsExactly("OldOperator");
    }
}
