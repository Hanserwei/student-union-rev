package com.studentunion.catalog.application.browse;

/** 车库公开排序选项，同值由档案标识倒序打破平局。 */
public enum ListingSort {
    /** 最新发布优先，作为车库初始顺序。 */
    TIME_DESC,
    /** 更早发布的档案优先。 */
    TIME_ASC,
    /** 人民币起步价从低到高，暂无人民币报价时排末尾。 */
    PRICE_ASC,
    /** 人民币起步价从高到低，暂无人民币报价时排末尾。 */
    PRICE_DESC
}
