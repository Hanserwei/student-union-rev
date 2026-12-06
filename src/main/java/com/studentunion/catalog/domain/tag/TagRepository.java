package com.studentunion.catalog.domain.tag;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.CrudRepository;

/** 以聚合及其当前版本为单位保存变更，乐观锁冲突由调用方决定重试策略。 */
public interface TagRepository extends CrudRepository<Tag, UUID> {

    /** 锁定标签根行，确保读取删除快照后不会再新增外键引用或并发修改版本。 */
    @Lock(LockMode.PESSIMISTIC_WRITE)
    Optional<Tag> findForDeletionById(UUID id);

    /** 将组内停用和启用的标签一起纳入删除前置检查。 */
    @Query("SELECT EXISTS(SELECT 1 FROM tag WHERE group_id=:groupId)")
    boolean hasTagsInGroup(UUID groupId);

    /** 返回当前作用域的最大展示序号，空集合返回 -1，供同事务追加。 */
    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM tag WHERE group_id = :groupId")
    int maxOrder(UUID groupId);
}
