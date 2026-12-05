package com.studentunion.catalog.application.admin.collection;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 同城档案在手工成员列表中的稳定标识和编辑顺序。
 *
 * @param listingId 运营手工选入专区的同城档案标识
 * @param sortOrder 手工选入档案的非负展示顺序，数值越小越靠前
 */
public record CollectionSelection(@NotNull UUID listingId, @PositiveOrZero int sortOrder) {
}
