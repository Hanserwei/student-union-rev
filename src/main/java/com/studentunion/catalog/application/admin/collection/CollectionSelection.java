package com.studentunion.catalog.application.admin.collection;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 同城档案在手工成员列表中的稳定标识和编辑顺序。 */
public record CollectionSelection(@NotNull UUID listingId, @PositiveOrZero int sortOrder) {
}
