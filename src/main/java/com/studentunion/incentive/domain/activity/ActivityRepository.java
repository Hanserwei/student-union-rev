package com.studentunion.incentive.domain.activity;

import java.util.UUID;

import org.springframework.data.repository.CrudRepository;

/** 运营配置的版本化写仓储。 */
public interface ActivityRepository extends CrudRepository<IncentiveActivity, UUID> {}
