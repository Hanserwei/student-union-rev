package com.studentunion.report.domain;

import java.util.Objects;
import java.util.UUID;

import org.springframework.data.relational.core.mapping.Column;

import com.studentunion.shared.domain.EntityId;

/** 报告关联的档案标识，存储列与同城外键配对。 */
public record ListingId(@Column("listing_id") UUID value) implements EntityId<UUID> {

    /** @throws NullPointerException 标识为空 */
    public ListingId {
        Objects.requireNonNull(value, "标识不能为空");
    }
}
