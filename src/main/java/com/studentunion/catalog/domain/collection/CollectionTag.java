package com.studentunion.catalog.domain.collection;

import java.util.UUID;

import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.tag.Tag;

/**
 * 关联表仅持有字典标识，保存聚合时不会更新共享标签。
 *
 * @param tagId 专区成员匹配规则所引用的标签字典项
 */
@Table("collection_tag")
record CollectionTag(AggregateReference<Tag, UUID> tagId) {
}
