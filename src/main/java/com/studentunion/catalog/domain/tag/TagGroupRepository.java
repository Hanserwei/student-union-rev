package com.studentunion.catalog.domain.tag;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.CrudRepository;

/** 以聚合及其当前版本为单位保存变更，乐观锁冲突由调用方决定重试策略。 */
public interface TagGroupRepository extends CrudRepository<TagGroup, UUID> {

    /** 锁定标签组根行，确保读取删除快照后不会再新增外键引用或并发修改版本。 */
    @Lock(LockMode.PESSIMISTIC_WRITE)
    Optional<TagGroup> findForDeletionById(UUID id);
}
