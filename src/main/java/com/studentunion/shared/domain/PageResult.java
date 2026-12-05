package com.studentunion.shared.domain;

import java.util.List;
import java.util.Objects;

/**
 * 通用分页读模型，保存当前页数据的不可变快照及查询时的总记录数。
 * 当前页记录数不得超过页长或总记录数。
 *
 * @param <T> 投影元素类型
 * @param items 当前页的不可变投影列表，无匹配记录或页码超出结果时可为空列表
 * @param query 取得当前页时使用的零基页码与页长
 * @param totalElements 全部匹配记录数，允许为零，用于计算总页数
 */
public record PageResult<T>(
        List<T> items,
        PageQuery query,
        long totalElements) {

    /**
     * 固化当前页列表并校验分页结果的一致性。
     *
     * @throws NullPointerException 分页条件、列表或其元素为空
     * @throws IllegalArgumentException 总记录数为负或当前页记录数超出页长、总记录数
     */
    public PageResult {
        items = List.copyOf(Objects.requireNonNull(items, "Page items must not be null"));
        Objects.requireNonNull(query, "Page query must not be null");

        if (totalElements < 0 || items.size() > query.size() || items.size() > totalElements) {
            throw new IllegalArgumentException("Page items must fit within the page size and total elements");
        }
    }

    /**
     * 依据总记录数和页长计算总页数，避免向上取整时发生 long 溢出。
     *
     * @return 总页数，无匹配记录时为零
     */
    public long totalPages() {
        return Math.ceilDiv(totalElements, query.size());
    }

    /**
     * 判断总记录数所对应的逻辑下一页是否存在。
     * 下一页的查询仍需满足 PageQuery 的最大偏移限制。
     *
     * @return 当前页之后仍有匹配记录时为 true
     */
    public boolean hasNext() {
        return (long) query.page() + 1 < totalPages();
    }

    /**
     * 判断当前页是否包含记录，超出总页数的查询也可能为空页。
     *
     * @return 当前页列表为空时为 true
     */
    public boolean isEmpty() {
        return items.isEmpty();
    }
}
