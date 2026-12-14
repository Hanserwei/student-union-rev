package com.studentunion.telegrambot.handler.catalog;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramCallbackQuery;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramPhotoSize;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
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
    @Autowired
    BotCallbackRepository tokens;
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
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log
                WHERE city_code = 'cd' AND action = 'LISTING_AVAILABILITY_CHANGED'
                """)
                .query(Integer.class).single()).isEqualTo(2);
    }

    @Test
    @DisplayName("同城一万零一百个较新模糊候选不影响精确写入，大小写和历史别名不参与匹配")
    void findsExactCodeBeyondPageLimit() {
        jdbc.sql("INSERT INTO city (code, name, site_domain) VALUES ('sz', '深圳', 'sz.example.org')").update();
        UUID district = jdbc.sql("""
                INSERT INTO district (id, city_code, code, name)
                VALUES (gen_random_uuid(), 'sz', 'a', '示例区') RETURNING id
                """).query(UUID.class).single();
        UUID id = jdbc.sql("""
                INSERT INTO listing (city_code, display_code, district_id, stage_name, modified_at)
                VALUES ('sz', 'Rare', ?, '目标', now() - interval '1 day') RETURNING id
                """).param(district).query(UUID.class).single();
        jdbc.sql("INSERT INTO listing_code_alias (city_code, listing_id, alias_code) VALUES ('sz', ?, 'Old')")
                .param(id).update();
        jdbc.sql("""
                INSERT INTO listing (city_code, display_code, district_id, stage_name)
                SELECT 'sz', 'Rare' || n, ?, 'Rare' FROM generate_series(1, 10100) n
                """).param(district).update();

        dispatcher.dispatch(message(71, "/avail sz rare open"));
        dispatcher.dispatch(message(72, "/avail sz Old open"));
        dispatcher.dispatch(message(73, "/avail sz Rare open"));

        assertThat(jdbc.sql("SELECT id FROM listing WHERE city_code = 'sz' AND version = 1")
                .query(UUID.class).list()).containsExactly(id);
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE city_code = 'sz'")
                .query(Long.class).single()).isOne();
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
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log
                WHERE city_code = 'hz' AND action = 'LISTING_AVAILABILITY_CHANGED'
                """)
                .query(Integer.class).single()).isOne();
    }

    @Test
    @DisplayName("原写事务回滚后刷新令牌仍有效且不重放旧版本操作")
    void refreshesAfterRollback() {
        jdbc.sql("INSERT INTO city (code, name, site_domain) VALUES ('wh', '武汉', 'wh.example.org')").update();
        UUID district = UUID.randomUUID();
        jdbc.sql("INSERT INTO district (id, city_code, code, name) VALUES (?, 'wh', 'b', '示例区')")
                .param(district).update();
        UUID id = jdbc.sql("""
                INSERT INTO listing (city_code, display_code, district_id, stage_name, age, version)
                VALUES ('wh', 'C10', ?, '示例', 28, 2) RETURNING id
                """).param(district).query(UUID.class).single();
        var target = new ListingTarget(id, new CityCode("wh"), "C10");
        var stale = new BotCallbackAction(ListingCommandService.AVAILABILITY,
                target.payload().put("availabilityStatus", "OPEN"), 1L, null);
        TelegramOperator owner = operators.findActiveOperator(301).orElseThrow();
        String write = tokens.issue(owner, stale);

        dispatcher.dispatch(click(61, write));

        var response = ArgumentCaptor.forClass(TelegramText.class);
        verify(api).editMessageCaption(any(), response.capture());
        assertThat(response.getValue().text()).contains("409");
        String refresh = Objects.requireNonNull(response.getValue().replyMarkup()).inlineKeyboard()
                .getFirst().getFirst().callbackData();
        dispatcher.dispatch(click(62, Objects.requireNonNull(refresh)));
        verify(api, times(2)).editMessageCaption(any(), response.capture());
        assertThat(response.getValue().text()).contains("C10", "版本号：2");
        assertThat(tokens.consume(owner, write.substring(BotCallbackRepository.PREFIX.length()))).isEmpty();
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE city_code = 'wh'")
                .query(Integer.class).single()).isZero();
    }

    private static TelegramUpdate click(long id, String token) {
        var chat = new TelegramChat(301, "private");
        var original = new TelegramMessage(30, chat, null, 100, null, List.of(new TelegramPhotoSize(1200, 460)));
        var callback = new TelegramCallbackQuery("q" + id, new TelegramUser(301, false, null), original, token);
        return new TelegramUpdate(id, null, callback);
    }

    private static TelegramUpdate message(long id, String text) {
        var chat = new TelegramChat(301, "private");
        return new TelegramUpdate(id, new TelegramMessage(id, chat, new TelegramUser(301, false, null), 100, text),
                null);
    }
}
