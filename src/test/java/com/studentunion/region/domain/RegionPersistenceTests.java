package com.studentunion.region.domain;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.region.CitySummary;
import com.studentunion.region.DistrictSummary;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 先注册容器扩展，让 Spring 在数据库仍在线时完成 Modulith 的关闭查询。
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("城市、行政区写仓储与公开地区目录")
class RegionPersistenceTests {

    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    private static final CityCode CD = new CityCode("cd");

    @Autowired CityRepository cities;
    @Autowired DistrictRepository districts;
    @Autowired RegionQueryPort regions;

    @Test
    @DisplayName("停用站点后不能再查询城市配置或行政区")
    void disabledCityIsHidden() {
        City cd = cities.save(new City(CD, "成都站", "cd.example.org", "https://support.example.org", true, 0));
        assertThat(regions.requireEnabledCity(CD).supportContactUrl()).isEqualTo("https://support.example.org");

        cd.setEnabled(false);
        cities.save(cd);

        assertThat(regions.enabledCities()).isEmpty();
        assertThatThrownBy(() -> regions.enabledDistricts(CD)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("停用行政区保留历史地名，但不能再用于筛选")
    void servesDistrictsByScope() {
        cities.save(new City(CD, "成都站", "cd.example.org", null, true, 0));
        UUID retired = UUID.randomUUID();
        districts.save(new District(retired, CD, "old", "原行政区", false, 0));
        districts.save(new District(UUID.randomUUID(), CD, "wh", "武侯区", true, 2));
        districts.save(new District(UUID.randomUUID(), CD, "jj", "锦江区", true, 1));

        assertThat(regions.enabledDistricts(CD)).extracting(DistrictSummary::code).containsExactly("jj", "wh");
        assertThat(regions.districtNames(CD)).extracting(DistrictSummary::code).containsExactly("old", "jj", "wh");
        assertThatThrownBy(() -> regions.requireEnabledDistrict(CD, retired)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("修订站点域名与客服入口后目录显示同一城市的新配置")
    void revisesSiteConfiguration() {
        City city = cities.save(new City(CD, "成都", "cd.example.org", null, true, 0));

        city.configure("成都站", "new.example.org", "https://help.example.org/cd");
        cities.save(city);

        assertThat(regions.requireEnabledCity(CD)).isEqualTo(
                new CitySummary("cd", "成都站", "new.example.org", "https://help.example.org/cd"));
    }

    @Test
    @DisplayName("已有城市的过期副本不能覆盖较新的站点配置")
    void rejectsStaleWrite() {
        cities.save(new City(CD, "成都站", "cd.example.org", null, true, 0));
        City stale = cities.findById(CD).orElseThrow();
        City latest = cities.findById(CD).orElseThrow();
        latest.reorder(2);
        cities.save(latest);

        stale.reorder(3);
        assertThatThrownBy(() -> cities.save(stale)).isInstanceOf(OptimisticLockingFailureException.class);
    }
}
