package com.studentunion.catalog.domain.tag;

import java.util.UUID;

import org.springframework.data.repository.CrudRepository;

/** 以聚合及其当前版本为单位保存变更，乐观锁冲突由调用方决定重试策略。 */
public interface TagGroupRepository extends CrudRepository<TagGroup, UUID> {
}
