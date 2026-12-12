package com.studentunion.content.application.admin;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

import com.studentunion.content.AnnouncementPublishedEvent;
import com.studentunion.content.application.ContentAudit;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.domain.EditorialArticle;
import com.studentunion.content.domain.Publication;
import com.studentunion.content.domain.announcement.Announcement;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.content.domain.announcement.AnnouncementRepository;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("公告发布事件与写事务")
class AnnouncementPublishedEventTests {
    private static final UUID ID = UUID.randomUUID();
    private static final CityCode CITY = new CityCode("cd");
    private static final Instant NOW = Instant.parse("2026-03-02T10:00:00Z");
    private static final ContentRevision SAVED = new ContentRevision(ID, 4);

    private final AnnouncementRepository items = mock(AnnouncementRepository.class);
    private final ContentEditContext context = mock(ContentEditContext.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final SimpleTransactionStatus transaction = new SimpleTransactionStatus();
    private final AnnouncementEditor editor = transactionalEditor();

    @BeforeEach
    void preparePublication() {
        when(transactions.getTransaction(any())).thenReturn(transaction);
        when(context.now()).thenReturn(NOW, NOW.plusSeconds(1));
    }

    @Test
    @DisplayName("即时发布在仓储保存时登记一次事件，省略城市参数时仍保留稿件归属")
    void publishesWithinTransaction() {
        Announcement draft = draft(CITY);

        ContentRevision result = editor.publish(ID, null, 3, null);

        assertThat(result).isEqualTo(SAVED);
        assertThat(draft).extracting("publication").isEqualTo(Publication.startingAt(NOW));
        ArgumentCaptor<AnnouncementPublishedEvent> captured = ArgumentCaptor.forClass(AnnouncementPublishedEvent.class);
        InOrder order = inOrder(transactions, items, context, events);
        order.verify(transactions).getTransaction(any());
        order.verify(context).changing(draft, CITY, null, 3);
        order.verify(items).save(draft);
        order.verify(events).publishEvent(captured.capture());
        order.verify(context).recorded(ID, CITY, ContentAudit.ANNOUNCEMENT_PUBLISHED, draft);
        order.verify(transactions).commit(transaction);
        verifyNoMoreInteractions(events);

        AnnouncementPublishedEvent event = captured.getValue();
        assertThat(event.eventId()).isNotNull().isNotEqualTo(ID);
        assertThat(event).isEqualTo(new AnnouncementPublishedEvent(event.eventId(), ID, CITY, "站务公告", NOW, NOW));
    }

    @Test
    @DisplayName("全站预约稿件的城市为空，未来生效时间与当前事件时间分别记录")
    void distinguishesScheduledTimeFromOccurrence() {
        Announcement draft = draft(null);
        Instant scheduled = NOW.plusSeconds(3600);

        editor.publish(ID, null, 3, scheduled);

        assertThat(draft).extracting("publication").isEqualTo(Publication.startingAt(scheduled));
        ArgumentCaptor<AnnouncementPublishedEvent> captured = ArgumentCaptor.forClass(AnnouncementPublishedEvent.class);
        verify(events).publishEvent(captured.capture());
        AnnouncementPublishedEvent event = captured.getValue();
        assertThat(event.cityCode()).isNull();
        assertThat(event.publishedAt()).isEqualTo(scheduled);
        assertThat(event.occurredAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("版本冲突时不发出公告事件")
    void skipsEventOnStaleVersion() {
        Announcement draft = draft(CITY);
        doThrow(new ConflictException("版本过期")).when(context).changing(draft, CITY, "cd", 2);

        assertThatThrownBy(() -> editor.publish(ID, "cd", 2, null)).isInstanceOf(ConflictException.class);

        verifyNoInteractions(events);
    }

    @Test
    @DisplayName("审计写入失败时回滚已登记事件的发布事务")
    void skipsEventOnAuditFailure() {
        Announcement draft = draft(CITY);
        when(context.recorded(ID, CITY, ContentAudit.ANNOUNCEMENT_PUBLISHED, draft))
                .thenThrow(new IllegalStateException("审计失败"));

        assertThatThrownBy(() -> editor.publish(ID, "cd", 3, null)).isInstanceOf(IllegalStateException.class);

        verify(transactions).rollback(transaction);
        verify(events).publishEvent(any(AnnouncementPublishedEvent.class));
    }

    @Test
    @DisplayName("事件登记失败时公告写事务一并回滚")
    void rollsBackWhenPublicationFails() {
        draft(CITY);
        doThrow(new IllegalStateException("登记失败")).when(events).publishEvent(any(AnnouncementPublishedEvent.class));

        assertThatThrownBy(() -> editor.publish(ID, "cd", 3, null)).isInstanceOf(IllegalStateException.class);

        verify(transactions).rollback(transaction);
    }

    private Announcement draft(@Nullable CityCode city) {
        var article = new EditorialArticle("站务公告", "摘要", "正文", null);
        var draft = new Announcement(ID, city, AnnouncementCategory.OFFICIAL, article, null, "编辑", null,
                new String[0], new String[0], List.of(), false, 0, Publication.draft());
        when(items.findById(ID)).thenReturn(Optional.of(draft));
        when(items.save(draft)).thenAnswer(_ -> {
            draft.domainEvents().forEach(events::publishEvent);
            draft.clearEvents();
            return draft;
        });
        when(context.recorded(ID, city, ContentAudit.ANNOUNCEMENT_PUBLISHED, draft)).thenReturn(SAVED);
        return draft;
    }

    /** 让真实事务注解决定拦截范围，无需启动应用或数据库即可核对事件与提交、回滚的先后关系。 */
    private AnnouncementEditor transactionalEditor() {
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactions);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var proxy = new ProxyFactory(new AnnouncementEditor(items, context));
        proxy.addAdvice(interceptor);
        return (AnnouncementEditor) proxy.getProxy();
    }
}
