package com.studentunion.identity.domain.referral;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jdbc.core.mapping.AggregateReference;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.annotation.Transient;
import org.springframework.data.domain.AfterDomainEventPublication;
import org.springframework.data.domain.DomainEvents;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.identity.ReferralQualifiedEvent;
import com.studentunion.identity.domain.account.UserAccount;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 单次邀请归因。只有受邀者完成可信绑定才会产生可幂等消费的资格事件。 */
@Table("user_referral")
public final class UserReferral extends AuditedAggregate {
    @Id private final UUID id;
    private final AggregateReference<UserAccount, UUID> inviterUserId;
    private final AggregateReference<UserAccount, UUID> inviteeUserId;
    private final String inviteCodeUsed;
    private ReferralStatus status;
    private @Nullable Instant qualifiedAt;
    @Transient private @Nullable ReferralQualifiedEvent event;

    @PersistenceCreator
    UserReferral(UUID id, AggregateReference<UserAccount, UUID> inviterUserId,
            AggregateReference<UserAccount, UUID> inviteeUserId, String inviteCodeUsed,
            ReferralStatus status, @Nullable Instant qualifiedAt) {
        if (inviterUserId.equals(inviteeUserId)) {
            throw new BusinessException("不能邀请自己");
        }
        this.id = id;
        this.inviterUserId = inviterUserId;
        this.inviteeUserId = inviteeUserId;
        this.inviteCodeUsed = inviteCodeUsed;
        this.status = status;
        this.qualifiedAt = qualifiedAt;
    }

    /** 创建尚未完成 Telegram 绑定的邀请；自邀会被拒绝。 */
    public static UserReferral pending(UUID inviter, UUID invitee, String code) {
        return new UserReferral(UUID.randomUUID(), AggregateReference.to(inviter), AggregateReference.to(invitee),
                code, ReferralStatus.PENDING_TELEGRAM_BINDING, null);
    }

    /** 首次确认已绑定时生效并登记事件；重复确认不会再次发放资格。 */
    public void qualify(boolean telegramBound, Instant now) {
        if (telegramBound && qualifiedAt == null) {
            status = ReferralStatus.QUALIFIED;
            qualifiedAt = now;
            event = new ReferralQualifiedEvent(UUID.randomUUID(), now, id, inviterUserId.getId(), inviteeUserId.getId());
        }
    }

    @DomainEvents
    List<ReferralQualifiedEvent> events() {
        return event == null ? List.of() : List.of(event);
    }

    @AfterDomainEventPublication
    void clearEvents() {
        event = null;
    }
}
