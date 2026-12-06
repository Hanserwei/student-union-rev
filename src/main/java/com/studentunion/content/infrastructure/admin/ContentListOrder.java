package com.studentunion.content.infrastructure.admin;

/** 后台内容列表的稳定分页顺序，SQL 片段仅从固定选项取值。 */
enum ContentListOrder {
    DISPLAY("sort_order ASC, id ASC"),
    PINNED("pinned DESC, pin_order ASC, modified_at DESC, id DESC"),
    MODIFIED("modified_at DESC, id DESC");

    final String sql;

    ContentListOrder(String sql) {
        this.sql = sql;
    }
}
