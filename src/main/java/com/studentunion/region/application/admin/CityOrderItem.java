package com.studentunion.region.application.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;

import com.studentunion.shared.order.VersionedOrder;

/**
 * 站点以城市代码作为主键，一个批次内每座城市只能出现一次。
 * @param code 已登记的站点代码
 * @param sortOrder 城市面板中的目标序号
 * @param expectedVersion 管理员读取站点时的版本
 */
public record CityOrderItem(@NotBlank String code, @PositiveOrZero int sortOrder, @PositiveOrZero long expectedVersion)
        implements VersionedOrder<String> {
    @Override
    public String key() {
        return code;
    }
}
