package com.studentunion.region.domain;

import java.util.Objects;

final class RegionFields {

    private RegionFields() {
    }

    static String required(String text) {
        if (Objects.requireNonNull(text, "地区字段不能为空").isBlank()) {
            throw new IllegalArgumentException("地区字段不能为空白");
        }
        return text;
    }

    static int order(int order) {
        if (order < 0) {
            throw new IllegalArgumentException("地区排序不能为负数");
        }
        return order;
    }
}
