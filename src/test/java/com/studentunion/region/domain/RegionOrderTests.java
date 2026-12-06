package com.studentunion.region.domain;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.shared.domain.CityCode;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("地区面板的独立排序")
class RegionOrderTests {
    @Test
    @DisplayName("停用城市重排后仍然停用")
    void reorderDisabledCity() {
        var city = new City(new CityCode("cd"), "成都", "cd.example.org", null, false, 3);

        city.reorder(1);

        assertThat(city).extracting("sortOrder", "enabled").containsExactly(1, false);
    }

    @Test
    @DisplayName("重排行政区保留启用状态和城市归属")
    void reorderDistrict() {
        var city = new CityCode("cd");
        var district = new District(UUID.randomUUID(), city, "jj", "锦江", true, 3);

        district.reorder(1);

        assertThat(district).extracting("sortOrder", "enabled", "cityCode").containsExactly(1, true, city);
    }
}
