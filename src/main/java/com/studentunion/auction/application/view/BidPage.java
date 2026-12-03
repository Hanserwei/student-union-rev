package com.studentunion.auction.application.view;

import java.util.List;

import org.jspecify.annotations.Nullable;

/** 按出价从高到低的连续切片；用 nextBeforeAmount 获取下一页，末页返回空游标。 */
public record BidPage(List<BidEntry> items, @Nullable Long nextBeforeAmount) {
    /** 固化本次查询的切片。 */
    public BidPage {
        items = List.copyOf(items);
    }
}
