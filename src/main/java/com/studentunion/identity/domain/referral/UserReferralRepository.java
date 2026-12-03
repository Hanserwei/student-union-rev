package com.studentunion.identity.domain.referral;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jdbc.core.mapping.AggregateReference;

import org.springframework.data.repository.CrudRepository;

import com.studentunion.identity.domain.account.UserAccount;

/** 邀请写仓储，按受邀方的唯一注册归因找到待激活关系。 */
public interface UserReferralRepository extends CrudRepository<UserReferral, UUID> {
    /** 仅通过受邀账号检索其唯一邀请关系。 */
    Optional<UserReferral> findByInviteeUserId(AggregateReference<UserAccount, UUID> inviteeUserId);
}
