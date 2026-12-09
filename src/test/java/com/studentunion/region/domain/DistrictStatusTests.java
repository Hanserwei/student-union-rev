package com.studentunion.region.domain;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("行政区启停的资料与删除前置条件")
class DistrictStatusTests {
    private final CityCode city = new CityCode("cd");
    private final District district = new District(UUID.randomUUID(), city, "jj", "锦江", true, 7);

    @Test
    @DisplayName("停用后可进入引用检查，城市、编码、名称和序号保留")
    void disablesWithoutChangingDirectory() {
        district.setEnabled(false);

        assertThatCode(district::requireDisabledForDeletion).doesNotThrowAnyException();
        assertThat(district).extracting("cityCode", "code", "name", "sortOrder").containsExactly(city, "jj", "锦江", 7);
    }

    @Test
    @DisplayName("从停用恢复为启用后重新受到删除保护")
    void protectsReactivatedDistrict() {
        district.setEnabled(false);
        district.setEnabled(true);

        assertThatThrownBy(district::requireDisabledForDeletion).isInstanceOf(ConflictException.class);
    }
}
