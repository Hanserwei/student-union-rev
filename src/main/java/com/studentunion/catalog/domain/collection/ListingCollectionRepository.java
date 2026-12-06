package com.studentunion.catalog.domain.collection;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.CrudRepository;

import com.studentunion.shared.domain.CityCode;

/** 以聚合及其当前版本为单位保存变更，乐观锁冲突由调用方决定重试策略。 */
public interface ListingCollectionRepository extends CrudRepository<ListingCollection, UUID> {

    /** 锁定专区根行，确保读取删除快照后不会再新增外键引用或并发修改版本。 */
    @Lock(LockMode.PESSIMISTIC_WRITE)
    Optional<ListingCollection> findForDeletionById(UUID id);

    /** 返回当前作用域的最大展示序号，空集合返回 -1，供同事务追加。 */
    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM collection WHERE city_code = :city")
    int maxOrder(CityCode city);
}
