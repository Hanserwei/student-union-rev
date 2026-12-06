package com.studentunion.catalog.domain.listing;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.CrudRepository;

import com.studentunion.shared.domain.CityCode;

/** 以聚合及其当前版本为单位保存变更，乐观锁冲突由调用方决定重试策略。 */
public interface ListingRepository extends CrudRepository<Listing, UUID> {

    /** 读取审核授权范围内的聚合；其他城市的档案与不存在的标识均返回空。 */
    Optional<Listing> findByIdAndCityCode(UUID id, CityCode cityCode);

    /** 锁定档案根行，确保读取删除快照后不会再新增外键引用或并发修改版本。 */
    @Lock(LockMode.PESSIMISTIC_WRITE)
    Optional<Listing> findForDeletionById(UUID id);
}
