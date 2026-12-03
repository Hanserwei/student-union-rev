package com.studentunion.identity.domain.account;

import java.util.UUID;

import org.springframework.data.repository.CrudRepository;

/** 账号资料的版本化写仓储。 */
public interface UserAccountRepository extends CrudRepository<UserAccount, UUID> {}
