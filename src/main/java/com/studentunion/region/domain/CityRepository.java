package com.studentunion.region.domain;

import com.studentunion.shared.domain.CityCode;

import org.springframework.data.repository.CrudRepository;

/** City 聚合写仓储，依据版本检测并发更新。 */
public interface CityRepository extends CrudRepository<City, CityCode> {
}
