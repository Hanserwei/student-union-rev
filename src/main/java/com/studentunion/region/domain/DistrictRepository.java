package com.studentunion.region.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.CrudRepository;

import com.studentunion.shared.domain.CityCode;

/** District 聚合写仓储，依据版本检测并发更新。 */
public interface DistrictRepository extends CrudRepository<District, UUID> {

    /** 锁定同城行政区根行，确保读取删除快照后不会再新增外键引用或并发修改版本。 */
    @Lock(LockMode.PESSIMISTIC_WRITE)
    Optional<District> findForDeletionByIdAndCityCode(UUID id, CityCode cityCode);

    /** 包括已停用的行政区；存在任何一条时都应保留城市。 */
    boolean existsByCityCode(CityCode code);
}
