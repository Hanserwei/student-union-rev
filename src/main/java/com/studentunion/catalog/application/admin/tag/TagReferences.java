package com.studentunion.catalog.application.admin.tag;

/**
 * 标签在两类运营规则中的使用量，包含草稿和下架资料的引用。
 * @param listingCount 当前关联档案数
 * @param collectionCount 当前关联专区数
 */
public record TagReferences(long listingCount, long collectionCount) {
}
