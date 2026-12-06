package com.studentunion.region.domain;

import java.util.Objects;
import java.util.UUID;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 隶属于单一城市的行政区，停用后不可作为新的车库筛选条件。 */
@Table("district")
public final class District extends AuditedAggregate {

    @Id private final UUID id;
    private final CityCode cityCode;
    private final String code;
    private String name;
    private boolean enabled;
    private int sortOrder;

    /**
     * 按预分配 ID 建立行政区，同城编码唯一性由数据库保证。
     * @throws IllegalArgumentException 排序为负、名称或编码为空白
     */
    public District(UUID id, CityCode cityCode, String code, String name, boolean enabled, int sortOrder) {
        this.id = Objects.requireNonNull(id, "行政区标识不能为空");
        this.cityCode = Objects.requireNonNull(cityCode, "所属城市不能为空");
        this.code = RegionFields.required(code);
        this.name = RegionFields.required(name);
        this.enabled = enabled;
        this.sortOrder = RegionFields.order(sortOrder);
    }

    /** 同城运营用例以聚合持久化归属校验路径，防止通过其他城市改写行政区。 */
    public CityCode cityCode() {
        return cityCode;
    }

    /** 行政区改名继续沿用稳定标识，已关联的档案随之显示新名称。 */
    public void rename(String name) {
        this.name = RegionFields.required(name);
    }

    /** 控制行政区是否出现在该城市的筛选面板。 */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** 调整同城行政区的显示顺序，越小越靠前。 */
    public void reorder(int sortOrder) {
        this.sortOrder = RegionFields.order(sortOrder);
    }

    /** @throws ConflictException 仍在使用的行政区须先停用再删除 */
    public void requireDisabledForDeletion() {
        if (enabled) {
            throw new ConflictException("请先停用行政区再删除");
        }
    }

    /** 返回行政区的业务编码，供删除审计保留可辨识的快照。 */
    public String code() {
        return code;
    }
}
