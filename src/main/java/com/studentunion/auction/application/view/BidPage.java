package com.studentunion.auction.application.view;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * 按出价从高到低的连续切片；用 nextBeforeAmount 获取下一页，末页返回空游标。
 *
 * @param items 本页按报价从高到低排列的公开出价记录
 * @param nextBeforeAmount 下一页游标，查询金额严格小于该整数积分的报价，已到末页时为空
 */
public record BidPage(List<BidEntry> items, @Nullable Long nextBeforeAmount) {
    /** 固化本次查询的切片。 */
    public BidPage {
        items = List.copyOf(items);
    }
}
