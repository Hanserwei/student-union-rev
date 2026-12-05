package com.studentunion.catalog.domain.listing;

import java.util.Objects;
import java.util.UUID;

import org.springframework.data.relational.core.mapping.Column;

import com.studentunion.shared.domain.EntityId;

/**
 * 档案保存的行政区引用，通过同城外键约束其归属。
 *
 * @param value 档案归属行政区的 UUID，保存时由同城外键核对
 */
public record DistrictId(@Column("district_id") UUID value) implements EntityId<UUID> {

    /** @throws NullPointerException 行政区标识为空 */
    public DistrictId {
        Objects.requireNonNull(value, "行政区标识");
    }
}
