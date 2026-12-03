package com.studentunion.catalog.domain.listing;

import java.util.Optional;
import java.util.UUID;

import com.studentunion.shared.domain.CityCode;

import org.springframework.data.repository.CrudRepository;

/** 以聚合及其当前版本为单位保存变更，乐观锁冲突由调用方决定重试策略。 */
public interface ListingRepository extends CrudRepository<Listing, UUID> {

    /** 读取审核授权范围内的聚合；其他城市的档案与不存在的标识均返回空。 */
    Optional<Listing> findByIdAndCityCode(UUID id, CityCode cityCode);
}
