package com.studentunion.region.infrastructure;

import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.region.application.admin.view.AdminCity;
import com.studentunion.region.application.admin.view.AdminDistrict;
import com.studentunion.region.application.admin.view.AdminRegionStats;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 运营读模型直接读取含停用城市与行政区的全量配置。 */
@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminRegionReader {
    private static final String CITIES = """
            SELECT c.code, c.name, c.site_domain, c.support_contact_url, c.enabled, c.sort_order, c.version,
                   c.created_at, c.modified_at, (SELECT count(*) FROM district d WHERE d.city_code = c.code) AS district_count
            FROM city c
            """;
    private static final String DISTRICTS = """
            SELECT id, city_code, code, name, enabled, sort_order, version, created_at, modified_at
            FROM district WHERE city_code = :city
            """;
    private final JdbcClient jdbc;

    AdminRegionReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 在同一快照内分别统计两级目录，行政区数量不会放大所属城市的计数。 */
    public AdminRegionStats stats() {
        return jdbc.sql("""
                SELECT c.total_cities, c.enabled_cities, d.total_districts, d.enabled_districts
                FROM (SELECT count(*) AS total_cities, count(*) FILTER (WHERE enabled) AS enabled_cities
                      FROM city) c
                CROSS JOIN (SELECT count(*) AS total_districts, count(*) FILTER (WHERE enabled) AS enabled_districts
                            FROM district) d
                """).query(AdminRegionStats.class).single();
    }

    /** 未指定城市时列出全站，同序条目按稳定代码排列。 */
    public List<AdminCity> cities(@Nullable CityCode city) {
        String order = " ORDER BY c.sort_order, c.code";
        if (city == null) {
            return jdbc.sql(CITIES + order).query(AdminCity.class).list();
        }
        return jdbc.sql(CITIES + " WHERE c.code = :city" + order).param("city", city.value())
                .query(AdminCity.class).list();
    }

    /** 以同城条件返回站点当前版本和维护时间。 */
    public AdminCity city(CityCode city) {
        return jdbc.sql(CITIES + " WHERE c.code = :city").param("city", city.value())
                .query(AdminCity.class).optional().orElseThrow(() -> new ResourceNotFoundException("城市不存在"));
    }

    /** 空城市目录返回空列表，无法定位站点时返回 404。 */
    public List<AdminDistrict> districts(CityCode city) {
        if (!jdbc.sql("SELECT EXISTS (SELECT 1 FROM city WHERE code = :city)").param("city", city.value())
                .query(Boolean.class).single()) {
            throw new ResourceNotFoundException("城市不存在");
        }
        return jdbc.sql(DISTRICTS + " ORDER BY sort_order, code").param("city", city.value())
                .query(AdminDistrict.class).list();
    }

    /** 重新读取已保存的同城行政区配置。 */
    public AdminDistrict district(CityCode city, UUID id) {
        return jdbc.sql(DISTRICTS + " AND id = :id").param("city", city.value()).param("id", id)
                .query(AdminDistrict.class).optional().orElseThrow(() -> new ResourceNotFoundException("行政区不存在"));
    }
}
