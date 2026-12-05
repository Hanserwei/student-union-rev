package com.studentunion.region.domain;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.region.CitySummary;
import com.studentunion.region.DistrictSummary;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.region.application.ReviewCitiesQuery;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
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
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final CityCode CD = new CityCode("cd");

    @Autowired CityRepository cities;
    @Autowired DistrictRepository districts;
    @Autowired RegionQueryPort regions;
    @Autowired ReviewCitiesQuery reviewCities;
    @Autowired JdbcClient jdbc;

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
    @DisplayName("审核员分城目录过滤停用站点，并依次按配置顺序和城市代码排序")
    void orderedReviewCities() {
        UUID reviewer = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO city(code,name,site_domain,enabled,sort_order) VALUES
                    ('sh','上海','sh.example.org',true,0), ('cd','成都','cd.example.org',true,1),
                    ('cq','重庆','cq.example.org',true,1), ('zz','郑州','zz.example.org',false,0)
                """).update();
        jdbc.sql("INSERT INTO user_account(id,username,display_name,invite_code,status) VALUES (?,'auditor','审核员','CODE','ACTIVE')")
                .param(reviewer).update();
        jdbc.sql("INSERT INTO user_role(user_id,role) VALUES (?,'REVIEWER')").param(reviewer).update();
        jdbc.sql("INSERT INTO reviewer_city_grant(user_id,city_code) SELECT ?,code FROM city").param(reviewer).update();

        CurrentUser actor = new CurrentUser(reviewer.toString(), Set.of(ActorRole.REVIEWER));
        assertThat(reviewCities.forReviewer(actor)).extracting(CitySummary::cityCode).containsExactly("sh", "cd", "cq");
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
