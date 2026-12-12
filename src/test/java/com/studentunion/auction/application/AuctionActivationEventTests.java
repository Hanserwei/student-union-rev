package com.studentunion.auction.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.studentunion.auction.AuctionActivatedEvent;
import com.studentunion.auction.application.admin.AuctionChangeReceipt;
import com.studentunion.auction.domain.AuctionConfiguration;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionSession;
import com.studentunion.auction.domain.AuctionSessions;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("竞拍上架事件")
class AuctionActivationEventTests {
    private static final Instant NOW = Instant.parse("2026-04-05T09:00:00Z");
    private static final AuctionConfiguration CONFIG = new AuctionConfiguration(
            "体验资格", "说明", "规则", "须知", null,
            new AuctionRules(350, 50, 60, 30, 300, "SAPPER", "工兵"),
            NOW.plusSeconds(60), NOW.plusSeconds(600));

    private final CurrentUser admin = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private final AuctionSessions sessions = mock();
    private final List<Object> events = new ArrayList<>();
    private final AuctionAdminService service = new AuctionAdminService(sessions, mock(), mock(), mock(), mock(),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void persistVersion() {
        // 用真实场次执行状态转换，仓储桩只模拟 JDBC 保存时回填的版本。
        when(sessions.save(any(AuctionSession.class))).thenAnswer(call -> {
            AuctionSession session = call.getArgument(0);
            ReflectionTestUtils.setField(session, "version", 2L);
            events.addAll(session.domainEvents());
            session.clearEvents();
            return session;
        });
    }

    @Test
    @DisplayName("创建时直接上架，发布一次含实际起拍价和截止时刻的事件")
    void createsActive() {
        AuctionChangeReceipt receipt = service.create(CONFIG, AuctionStatus.ACTIVE, null, admin);

        assertActivation(receipt.auctionId());
    }

    @Test
    @DisplayName("待上架场次保存后不通知")
    void createsScheduled() {
        service.create(CONFIG, AuctionStatus.SCHEDULED, null, admin);

        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("已有场次通过版本核对并激活后发布一次上架事件")
    void activatesScheduled() {
        AuctionSession session = stored(AuctionSession.schedule(CONFIG));

        service.activate(session.id(), 1L, admin);

        assertActivation(session.id());
    }

    @Test
    @DisplayName("编辑已上架但尚未开拍的场次不重复通知")
    void revisesActive() {
        AuctionSession session = stored(AuctionSession.publish(CONFIG));

        service.revise(session.id(), CONFIG, 1L, admin);

        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("重复激活被场次拒绝时不发事件")
    void rejectsSecondActivation() {
        AuctionSession session = stored(AuctionSession.publish(CONFIG));

        assertThatThrownBy(() -> service.activate(session.id(), 1L, admin)).isInstanceOf(ConflictException.class);

        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("场次未能保存时不发布上架事件")
    void doesNotAnnounceFailedSave() {
        AuctionSession session = stored(AuctionSession.schedule(CONFIG));
        doThrow(new ConflictException("保存失败")).when(sessions).save(session);

        assertThatThrownBy(() -> service.activate(session.id(), 1L, admin))
                .isInstanceOf(ConflictException.class)
                .hasMessage("保存失败");

        assertThat(events).isEmpty();
    }

    private AuctionSession stored(AuctionSession session) {
        ReflectionTestUtils.setField(session, "version", 1L);
        when(sessions.lockById(session.id())).thenReturn(Optional.of(session));
        return session;
    }

    private void assertActivation(UUID auctionId) {
        assertThat(events).singleElement().isInstanceOfSatisfying(AuctionActivatedEvent.class, event -> {
            assertThat(event.eventId()).isNotNull();
            assertThat(event.auctionId()).isEqualTo(auctionId);
            assertThat(event.title()).isEqualTo(CONFIG.title());
            assertThat(event.startingPrice()).isEqualTo(350);
            assertThat(event.endsAt()).isEqualTo(CONFIG.scheduledEndsAt());
            assertThat(event.occurredAt()).isEqualTo(NOW);
        });
    }
}
