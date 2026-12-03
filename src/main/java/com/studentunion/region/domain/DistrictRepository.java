package com.studentunion.region.domain;

import java.util.UUID;

import org.springframework.data.repository.CrudRepository;

/** District 聚合写仓储，依据版本检测并发更新。 */
public interface DistrictRepository extends CrudRepository<District, UUID> {
}
