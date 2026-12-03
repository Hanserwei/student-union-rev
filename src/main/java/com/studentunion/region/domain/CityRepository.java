package com.studentunion.region.domain;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

import com.studentunion.shared.domain.CityCode;

/** City 聚合写仓储，依据版本检测并发更新。 */
public interface CityRepository extends CrudRepository<City, CityCode> {

    /** 查找仍以旧大小写或末尾点保存的同名站点，排除当前城市自己的配置。 */
    @Query("""
            SELECT EXISTS (SELECT 1 FROM city WHERE code <> :code AND lower(rtrim(site_domain, '.')) = :domain)
            """)
    boolean domainHeldByAnotherCity(CityCode code, String domain);
}
