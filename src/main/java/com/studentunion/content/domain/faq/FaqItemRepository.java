package com.studentunion.content.domain.faq;

import java.util.UUID;

import org.springframework.data.repository.CrudRepository;

/** 官方问答写仓储，保存时校验聚合版本及同步其所有从属数据。 */
public interface FaqItemRepository extends CrudRepository<FaqItem, UUID> {
}
