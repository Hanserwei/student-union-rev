package com.studentunion.catalog.domain.tag;

import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.CatalogValues;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 标签字典项以稳定编码参与筛选，解释及扶持说明与快捷筛选入口独立配置。 */
@Table("tag")
public final class Tag extends AuditedAggregate {

    @Id private final UUID id;
    private final AggregateReference<TagGroup, UUID> groupId;
    private final String code;
    private String name;
    private String description;
    private @Nullable String supportNote;
    private boolean quickFilter;
    private int sortOrder;
    private boolean enabled;

    /** 创建或恢复某分组的标签，档案与专区始终通过标识关联。 */
    public Tag(UUID id, AggregateReference<TagGroup, UUID> groupId, String code, String name, String description,
            @Nullable String supportNote, boolean quickFilter, int sortOrder, boolean enabled) {
        this.id = Objects.requireNonNull(id, "标签标识");
        this.groupId = Objects.requireNonNull(groupId, "所属分组");
        this.code = CatalogValues.required(code, "标签编码");
        describe(name, description, supportNote);
        configure(quickFilter, sortOrder, enabled);
    }

    /** 调整释义及可选的扶持说明，供所有引用该标签的详情统一读取。 */
    public void describe(String name, String description, @Nullable String supportNote) {
        CatalogValues.required(name, "标签名称");
        Objects.requireNonNull(description, "标签释义");
        this.name = name;
        this.description = description;
        this.supportNote = supportNote;
    }

    /** 启用状态和快捷入口由字典统一控制，标签标识始终保留。 */
    public void configure(boolean quickFilter, int sortOrder, boolean enabled) {
        this.sortOrder = CatalogValues.order(sortOrder);
        this.quickFilter = quickFilter;
        this.enabled = enabled;
    }
}
