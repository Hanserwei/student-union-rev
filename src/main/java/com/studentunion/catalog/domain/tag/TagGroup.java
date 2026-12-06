package com.studentunion.catalog.domain.tag;

import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.CatalogValues;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 标签分组管理筛选面板的分区、排序与选择方式。停用分组时所属标签自动退出公开字典。 */
@Table("tag_group")
public final class TagGroup extends AuditedAggregate {

    @Id private final UUID id;
    private String code;
    private String name;
    private boolean multiSelect;
    private int sortOrder;
    private boolean enabled;

    /** 创建或恢复一个分组，代码在不同城市间保持唯一。 */
    public TagGroup(UUID id, String code, String name, boolean multiSelect, int sortOrder, boolean enabled) {
        this.id = Objects.requireNonNull(id, "分组标识");
        this.code = CatalogValues.required(code, "分组编码");
        configure(name, multiSelect, sortOrder, enabled);
    }

    /** 更新公开筛选编码，关联的标签继续按分组 UUID 定位。 */
    public void recode(String code) {
        this.code = CatalogValues.required(code, "分组编码");
    }

    /** 维护筛选面板的名称、选择方式、顺序与启用状态。 */
    public void configure(String name, boolean multiSelect, @Nullable Integer sortOrder, boolean enabled) {
        CatalogValues.required(name, "分组名称");
        if (sortOrder != null) {
            reorder(sortOrder);
        }
        this.name = name;
        this.multiSelect = multiSelect;
        this.enabled = enabled;
    }

    /** 返回标签组的业务编码，供删除审计保留可辨识的快照。 */
    public String code() {
        return code;
    }

    /** 仅调整展示顺序。负值无法作为字典项的位置。 */
    public void reorder(int sortOrder) {
        this.sortOrder = CatalogValues.order(sortOrder);
    }
}
