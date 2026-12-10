package com.studentunion.region.application.admin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.region.application.RegionAudit;
import com.studentunion.region.application.admin.view.AdminCity;
import com.studentunion.region.application.admin.view.AdminDistrict;
import com.studentunion.region.infrastructure.AdminRegionReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@Transactional
@ActiveProfiles("test")
@WithMockUser(username = "00000000-0000-0000-0000-000000000001", roles = "ADMIN")
@DisplayName("站点后台读写及状态审计")
class RegionAdminPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final CityCode CD = new CityCode("cd");
    @Autowired
    JdbcClient jdbc;
    @Autowired
    RegionAdminService writes;
    @Autowired
    AdminRegionReader reads;

    @Test
    @DisplayName("停用城市仍进入管理列表，状态和版本记录在同一条审计流水中")
    void auditsCityStatus() {
        AdminCity city = writes.createCity(CD, new CityProfile("成都", "cd.example.org", null, 1), true, null);
        writes.createDistrict(CD, "jj", "锦江", false, 0, null);

        AdminCity stopped = writes.status(CD, false, city.version(), "运营维护");

        assertThat(stopped.enabled()).isFalse();
        assertThat(stopped.districtCount()).isOne();
        assertThat(stopped.version()).isGreaterThan(city.version());
        assertThat(reads.cities(null)).containsExactly(stopped);
        assertThat(jdbc.sql("""
                SELECT reason FROM admin_audit_log WHERE action = :action AND city_code = 'cd'
                  AND detail_json->>'enabled' = 'false'
                """)
                .param("action", RegionAudit.CITY_STATUS_CHANGED.code()).query(String.class).single())
                .isEqualTo("运营维护");
    }

    @Test
    @DisplayName("两个站点提交仅大小写或末尾点不同的域名时拒绝重名")
    void rejectsNormalizedDomainCollision() {
        writes.createCity(new CityCode("cq"), new CityProfile("重庆", "Site.Example.org.", null, 0), true, null);

        assertThatThrownBy(() -> writes.createCity(CD, new CityProfile("成都", "SITE.example.org", null, 0), true, null))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("同一顺序的行政区按编码显示，停用行政区仍可编辑并保留原 ID")
    void editsDistricts() {
        writes.createCity(CD, new CityProfile("成都", "cd.example.org", null, 0), true, null);
        AdminDistrict old = writes.createDistrict(CD, "wh", "武侯", false, 0, null);
        writes.createDistrict(CD, "jj", "锦江", true, 0, null);

        AdminDistrict revised = writes.editDistrict(CD, old.id(), "武侯区", true, 0, old.version());

        assertThat(reads.districts(CD)).extracting(AdminDistrict::code).containsExactly("jj", "wh");
        assertThat(revised.name()).isEqualTo("武侯区");
        assertThatThrownBy(() -> writes.editDistrict(CD, old.id(), "旧稿", false, 0, old.version()))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> reads.districts(new CityCode("xx"))).isInstanceOf(ResourceNotFoundException.class);
    }
}
