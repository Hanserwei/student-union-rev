package com.studentunion.incentive.domain.task;

import java.util.UUID;

import org.springframework.data.repository.CrudRepository;

/** 运营配置的版本化写仓储。 */
public interface TaskDefinitionRepository extends CrudRepository<TaskDefinition, UUID> {}
