package com.studentunion.identity.domain.account;

import java.util.UUID;

import org.springframework.data.repository.CrudRepository;

/** 认证凭据的版本化写仓储。 */
public interface UserCredentialRepository extends CrudRepository<UserCredential, UUID> {}
