package com.studentunion.region.application.admin;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.region.application.RegionAudit;
import com.studentunion.region.application.admin.view.AdminDistrict;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@WithMockUser(username = "00000000-0000-0000-0000-000000000091", roles = "ADMIN")
@DisplayName("地区删除的状态、跨模块外键及审计")
class RegionDeletionPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    RegionAdminService regions;
    @Autowired
    JdbcClient jdbc;

    @Test
    @DisplayName("停用空城市删除后仍能按城市编码与历史版本查到审计")
    void removesCity() {
        CityCode city = createCity(false);

        regions.deleteCity(city, 0, "重复站点");

        assertThat(jdbc.sql("SELECT count(*) FROM city WHERE code=?").param(city.value()).query(Long.class).single())
                .isZero();
        assertThat(jdbc.sql("""
                SELECT reason FROM admin_audit_log WHERE city_code=? AND target_id=? AND action=?
                  AND detail_json->>'code'=? AND detail_json->>'version'='0'
                """)
                .params(city.value(), city.value(), RegionAudit.CITY_DELETED.code(), city.value()).query(String.class)
                .single()).isEqualTo("重复站点");
    }

    @Test
    @DisplayName("启用城市拒绝删除并保留原记录")
    void enabledCity() {
        CityCode city = createCity(true);

        assertThatThrownBy(() -> regions.deleteCity(city, 0, "清理"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("停用");
        assertNoDeletion(city);
    }

    @Test
    @DisplayName("即使全部行政区已停用也要先清空城市目录")
    void cityWithDistrict() {
        CityCode city = createCity(false);
        regions.createDistrict(city, "d", "城区", false, 0, null);

        assertThatThrownBy(() -> regions.deleteCity(city, 0, "清理"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("行政区");
        assertNoDeletion(city);
    }

    @Test
    @DisplayName("跨模块专区外键阻止空目录城市删除，返回业务冲突并回滚删除")
    void cityWithCollection() {
        CityCode city = createCity(false);
        jdbc.sql("INSERT INTO collection(city_code,slug,title,rule_mode) VALUES (?,'guide','专区','MANUAL')")
                .param(city.value()).update();

        assertThatThrownBy(() -> regions.deleteCity(city, 0, "清理"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("关联业务数据");
        assertNoDeletion(city);
    }

    @Test
    @DisplayName("停用行政区删除后保留其同城编码及 UUID 审计")
    void removesDistrict() {
        CityCode city = createCity(true);
        AdminDistrict district = regions.createDistrict(city, "jj", "城区", false, 0, null);

        regions.deleteDistrict(city, district.id(), district.version(), "合并行政区");

        assertThat(jdbc.sql("SELECT count(*) FROM district WHERE id=?").param(district.id()).query(Long.class).single())
                .isZero();
        assertThat(jdbc.sql("""
                SELECT reason FROM admin_audit_log WHERE city_code=? AND target_id=? AND action=?
                  AND detail_json->>'code'='jj' AND detail_json->>'version'='0'
                """)
                .params(city.value(), district.id().toString(), RegionAudit.DISTRICT_DELETED.code()).query(String.class)
                .single()).isEqualTo("合并行政区");
    }

    @Test
    @DisplayName("启用中的行政区拒绝删除")
    void enabledDistrict() {
        CityCode city = createCity(true);
        AdminDistrict district = regions.createDistrict(city, "jj", "城区", true, 0, null);

        assertThatThrownBy(() -> regions.deleteDistrict(city, district.id(), district.version(), "清理"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("停用");
        assertNoDeletion(city);
    }

    @Test
    @DisplayName("档案引用阻止删除停用行政区，数据库约束名称不会传给客户端")
    void referencedDistrict() {
        CityCode city = createCity(true);
        AdminDistrict district = regions.createDistrict(city, "jj", "城区", false, 0, null);
        jdbc.sql("INSERT INTO listing(city_code,display_code,district_id,stage_name) VALUES (?,'A1',?,'花名')")
                .params(city.value(), district.id()).update();

        assertThatThrownBy(() -> regions.deleteDistrict(city, district.id(), district.version(), "清理"))
                .isInstanceOf(ConflictException.class).hasMessage("行政区仍被档案引用，无法删除");
        assertNoDeletion(city);
    }

    private CityCode createCity(boolean enabled) {
        CityCode city = new CityCode(UUID.randomUUID().toString().substring(0, 8));
        regions.createCity(city, new CityProfile("站点", city.value() + ".example.org", null, 0), enabled, null);
        return city;
    }

    private void assertNoDeletion(CityCode city) {
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE city_code=? AND action LIKE '%DELETED'")
                .param(city.value()).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM city WHERE code=?").param(city.value()).query(Long.class).single())
                .isOne();
    }
}
