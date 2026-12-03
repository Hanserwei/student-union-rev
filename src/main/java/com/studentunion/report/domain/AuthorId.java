package com.studentunion.report.domain;

import java.util.Objects;
import java.util.UUID;

import org.springframework.data.relational.core.mapping.Column;

import com.studentunion.shared.domain.EntityId;

/** 报告作者的站内标识。游客报告没有作者引用。 */
public record AuthorId(@Column("author_user_id") UUID value) implements EntityId<UUID> {

    /** @throws NullPointerException 标识为空 */
    public AuthorId {
        Objects.requireNonNull(value, "标识不能为空");
    }
}
