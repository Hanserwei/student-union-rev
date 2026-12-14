package com.studentunion.region.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Query;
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

    /** 返回当前作用域的最大展示序号，空集合返回 -1，供同事务追加。 */
    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM district WHERE city_code = :city")
    int maxOrder(CityCode city);

    /** FOR SHARE 同时阻止两个启用标志被更新，普通外键检查使用的键共享锁无法覆盖停用操作。 */
    @Query("""
            SELECT d.id FROM city c JOIN district d ON d.city_code = c.code
            WHERE c.code = :city AND d.id = :districtId AND c.enabled AND d.enabled
            FOR SHARE OF c, d
            """)
    Optional<UUID> lockEnabledDistrict(CityCode city, UUID districtId);
}
