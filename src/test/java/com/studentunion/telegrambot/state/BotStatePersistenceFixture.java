package com.studentunion.telegrambot.state;

import java.time.Clock;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.mockito.Mockito.when;

/** 各状态测试复用时钟和数据库装配。每类持有独立容器，避免并发计数和清理跨场景污染。 */
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@ActiveProfiles("test")
abstract class BotStatePersistenceFixture {
    static final Instant MIDNIGHT = Instant.parse("2026-05-01T00:00:00Z");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    JdbcClient jdbc;
    @MockitoBean
    Clock clock;

    @BeforeEach
    void setClock() {
        when(clock.instant()).thenReturn(MIDNIGHT);
    }
}
