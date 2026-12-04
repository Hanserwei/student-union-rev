package com.studentunion.region.infrastructure;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.region.CitySummary;
import com.studentunion.region.DistrictSummary;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ResourceNotFoundException;

@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class JdbcRegionQueries implements RegionQueryPort {

    private static final String CITIES = """
            SELECT code AS city_code, name, site_domain, support_contact_url
            FROM city WHERE enabled
            """;
    private static final String DISTRICTS = """
            SELECT id, code, name FROM district WHERE city_code = :city
            """;

    private final JdbcClient jdbc;

    JdbcRegionQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean cityExists(CityCode city) {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM city WHERE code = :city)")
                .param("city", city.value()).query(Boolean.class).single();
    }

    @Override
    public List<CitySummary> enabledCities() {
        return jdbc.sql(CITIES + " ORDER BY sort_order, code").query(CitySummary.class).list();
    }

    @Override
    public CitySummary requireEnabledCity(CityCode city) {
        return jdbc.sql(CITIES + " AND code = :city").param("city", city.value())
                .query(CitySummary.class).optional().orElseThrow(() -> new ResourceNotFoundException("城市未开放"));
    }

    @Override
    public List<DistrictSummary> enabledDistricts(CityCode city) {
        requireEnabledCity(city);
        return jdbc.sql(DISTRICTS + " AND enabled ORDER BY sort_order, id").param("city", city.value())
                .query(DistrictSummary.class).list();
    }

    @Override
    public List<DistrictSummary> districtNames(CityCode city) {
        requireEnabledCity(city);
        return jdbc.sql(DISTRICTS + " ORDER BY sort_order, id").param("city", city.value())
                .query(DistrictSummary.class).list();
    }

    @Override
    public Map<UUID, String> districtNamesInEnabledCities(Collection<UUID> districtIds) {
        if (districtIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        jdbc.sql("""
                SELECT d.id, d.name FROM district d JOIN city c ON c.code = d.city_code
                WHERE c.enabled AND d.id = ANY(:ids)
                """).param("ids", districtIds.toArray(UUID[]::new)).query(rs -> {
                    names.put(rs.getObject("id", UUID.class), rs.getString("name"));
                });
        return Map.copyOf(names);
    }

    @Override
    public DistrictSummary requireEnabledDistrict(CityCode city, UUID id) {
        requireEnabledCity(city);
        return jdbc.sql(DISTRICTS + " AND enabled AND id = :id").param("city", city.value()).param("id", id)
                .query(DistrictSummary.class).optional().orElseThrow(() ->
                        new BusinessException(ErrorCode.VALIDATION_FAILED, "请选择当前城市已启用的行政区"));
    }
}
