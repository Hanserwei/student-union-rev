package com.studentunion.region.domain;

import java.util.Optional;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.CrudRepository;

import com.studentunion.shared.domain.CityCode;

/** City 聚合写仓储，依据版本检测并发更新。 */
public interface CityRepository extends CrudRepository<City, CityCode> {

    /** 按规范化后的主机名检查其他站点是否已占用，数据库唯一键裁决并发写入。 */
    @Query("""
            SELECT EXISTS (SELECT 1 FROM city WHERE code <> :code AND site_domain = :domain)
            """)
    boolean domainHeldByAnotherCity(CityCode code, String domain);

    /** 锁定城市根行，确保读取删除快照后不会再新增外键引用或并发修改版本。 */
    @Lock(LockMode.PESSIMISTIC_WRITE)
    Optional<City> findForDeletionByCode(CityCode code);

    /** 返回当前作用域的最大展示序号，空集合返回 -1，供同事务追加。 */
    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM city")
    int maxOrder();
}
