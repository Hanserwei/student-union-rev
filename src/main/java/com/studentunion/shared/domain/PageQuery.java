package com.studentunion.shared.domain;

/**
 * CQRS-lite 偏移分页查询约束。页码从零开始，限制页长及最大偏移，
 * 防止任意深分页对数据库产生不可控的扫描开销。
 *
 * @param page 从零开始的页码，与页长相乘所得记录偏移最多为 10000
 * @param size 每页请求的记录数，范围 1–100，未指定时使用 20
 */
public record PageQuery(int page, int size) {

    /** 未指定页长时使用的条数。 */
    public static final int DEFAULT_SIZE = 20;
    /** 单次查询允许的最大页长。 */
    public static final int MAX_SIZE = 100;
    /** 允许的最大记录偏移，包含该边界。 */
    public static final long MAX_OFFSET = 10_000;

    /**
     * 确保偏移计算与查询上限均有效，乘法按 long 计算以避免整型溢出。
     *
     * @throws IllegalArgumentException 页码、页长或计算后的偏移超出允许范围
     */
    public PageQuery {
        if (page < 0) {
            throw new IllegalArgumentException("Page must be zero or greater");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("Size must be between 1 and " + MAX_SIZE);
        }
        if ((long) page * size > MAX_OFFSET) {
            throw new IllegalArgumentException("Offset must not exceed " + MAX_OFFSET);
        }
    }

    /**
     * 使用默认页长创建分页查询。
     *
     * @param page 从零开始的页码
     * @return 经过边界校验的分页查询
     * @throws IllegalArgumentException 页码或偏移超出允许范围
     */
    public static PageQuery of(int page) {
        return of(page, DEFAULT_SIZE);
    }

    /**
     * 创建具有指定页码与页长的查询。
     *
     * @param page 从零开始的页码
     * @param size 介于 1 和 MAX_SIZE 之间的页长
     * @return 经过边界校验的分页查询
     * @throws IllegalArgumentException 页码、页长或偏移超出允许范围
     */
    public static PageQuery of(int page, int size) {
        return new PageQuery(page, size);
    }

    /**
     * 返回可用于参数化 SQL OFFSET 的记录偏移。
     *
     * @return 介于零和 MAX_OFFSET 之间的偏移
     */
    public long offset() {
        return (long) page * size;
    }
}
