package com.studentunion.telegrambot.handler.catalog;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("营业状态快捷指令与投递确认")
class AvailabilityDeliveryPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    TelegramUpdateDispatcher dispatcher;
    @Autowired
    JdbcClient jdbc;
    @MockitoBean
    TelegramOperatorLookup operators;
    @MockitoBean
    TelegramApiClient api;

    @BeforeEach
    void bind() {
        UUID id = UUID.randomUUID();
        var actor = new CurrentUser(id.toString(), Set.of(ActorRole.ADMIN));
        when(operators.findActiveOperator(301))
                .thenReturn(Optional.of(new TelegramOperator(id, "admin", "管理员", actor, 301)));
    }

    @Test
    @Sql("/catalog/discovery.sql")
    @DisplayName("重投旧营业状态指令还原原版本回执，不覆盖较新的修改，也不追加审计")
    void duplicateAvailability() {
        TelegramUpdate first = message(31, "/avail cd A10 resting");
        dispatcher.dispatch(first);
        dispatcher.dispatch(message(32, "/avail cd A10 open"));

        dispatcher.dispatch(first);

        verify(api).sendMessage(eq(301L), contains("原操作版本 1"));
        assertThat(jdbc.sql("SELECT availability_status FROM listing WHERE city_code = 'cd' AND display_code = 'A10'")
                .query(String.class).single()).isEqualTo("OPEN");
        assertThat(jdbc.sql(
                "SELECT count(*) FROM admin_audit_log WHERE city_code = 'cd' AND action = 'LISTING_AVAILABILITY_CHANGED'")
                .query(Integer.class).single()).isEqualTo(2);
    }

    @Test
    @DisplayName("同一目标较早发出的指令首次到达时已过时，整次操作和审计均回滚")
    void outOfOrderFirstDelivery() {
        jdbc.sql("INSERT INTO city (code, name, site_domain) VALUES ('hz', '杭州', 'hz.example.org')").update();
        UUID district = UUID.randomUUID();
        jdbc.sql("INSERT INTO district (id, city_code, code, name) VALUES (?, 'hz', 'a', '示例区')")
                .param(district).update();
        jdbc.sql("""
                INSERT INTO listing (city_code, display_code, district_id, stage_name, age)
                VALUES ('hz','B10',?,'示例',28)
                """).param(district).update();

        dispatcher.dispatch(message(52, "/avail hz B10 open"));
        dispatcher.dispatch(message(51, "/avail hz B10 resting"));

        assertThat(jdbc.sql("SELECT availability_status FROM listing WHERE city_code = 'hz' AND display_code = 'B10'")
                .query(String.class).single()).isEqualTo("OPEN");
        assertThat(jdbc.sql(
                "SELECT count(*) FROM admin_audit_log WHERE city_code = 'hz' AND action = 'LISTING_AVAILABILITY_CHANGED'")
                .query(Integer.class).single()).isOne();
    }

    private static TelegramUpdate message(long id, String text) {
        var chat = new TelegramChat(301, "private");
        return new TelegramUpdate(id, new TelegramMessage(id, chat, new TelegramUser(301, false, null), 100, text),
                null);
    }
}
