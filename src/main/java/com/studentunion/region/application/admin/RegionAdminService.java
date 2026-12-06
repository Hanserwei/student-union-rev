package com.studentunion.region.application.admin;

import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.region.application.admin.view.AdminCity;
import com.studentunion.region.application.admin.view.AdminDistrict;
import com.studentunion.region.domain.City;
import com.studentunion.region.domain.CityRepository;
import com.studentunion.region.domain.District;
import com.studentunion.region.domain.DistrictRepository;
import com.studentunion.region.infrastructure.AdminRegionReader;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.jdbc.ForeignKeyConflict;
import com.studentunion.shared.security.CurrentUserResolver;

/** 站点及行政区按各自聚合版本更新，数据库唯一键裁决并发创建。 */
@Service
@Transactional
public class RegionAdminService {
    private final CityRepository cities;
    private final DistrictRepository districts;
    private final AdminRegionReader reads;
    private final AdminAuditRecorder audit;
    private final CurrentUserResolver actors;

    RegionAdminService(CityRepository cities, DistrictRepository districts, AdminRegionReader reads,
            AdminAuditRecorder audit, CurrentUserResolver actors) {
        this.cities = cities;
        this.districts = districts;
        this.reads = reads;
        this.audit = audit;
        this.actors = actors;
    }

    /** 新站点以预分配城市编码插入，重复编码或域名返回冲突。 */
    public AdminCity createCity(CityCode code, String name, String domain, @Nullable String contact,
            boolean enabled, int sortOrder, @Nullable Long expectedVersion) {
        AggregateVersions.requireNew(expectedVersion);
        City city = new City(code, name, domain, contact, enabled, sortOrder);
        City saved = saveCity(code, city);
        audit.record(actors.resolve(), "region", "CITY_CREATED", "CITY", code.value(), code,
                null, Map.of("version", saved.version()));
        return reads.city(code);
    }

    /** 编辑站点资料和排序，启停决策由单独用例留痕。 */
    public AdminCity editCity(CityCode code, String name, String domain, @Nullable String contact,
            int sortOrder, long expectedVersion) {
        City city = city(code);
        AggregateVersions.require(city, expectedVersion);
        city.configure(name, domain, contact);
        city.reorder(sortOrder);
        City saved = saveCity(code, city);
        audit.record(actors.resolve(), "region", "CITY_UPDATED", "CITY", code.value(), code,
                null, Map.of("version", saved.version()));
        return reads.city(code);
    }

    /** 状态变更和审计共享事务，审计失败时回滚公开站点的可见性变更。 */
    public AdminCity status(CityCode code, boolean enabled, long expectedVersion, String reason) {
        City city = city(code);
        AggregateVersions.require(city, expectedVersion);
        city.setEnabled(enabled);
        City saved = cities.save(city);
        audit.record(actors.resolve(), "region", "CITY_STATUS_CHANGED", "CITY", code.value(), code,
                reason, Map.of("enabled", enabled, "version", saved.version()));
        return reads.city(code);
    }

    /** 已停用站点仍可维护行政区，以便重新启用前完成配置。 */
    public AdminDistrict createDistrict(CityCode code, String districtCode, String name, boolean enabled, int order,
            @Nullable Long expectedVersion) {
        AggregateVersions.requireNew(expectedVersion);
        city(code);
        UUID id = UUID.randomUUID();
        District district = districts.save(new District(id, code, districtCode, name, enabled, order));
        audit.record(actors.resolve(), "region", "DISTRICT_CREATED", "DISTRICT", id.toString(), code,
                null, Map.of("version", district.version()));
        return reads.district(code, id);
    }

    /** 异城行政区与不存在的行政区统一返回 404，先核归属再判断版本。 */
    public AdminDistrict editDistrict(CityCode code, UUID id, String name, boolean enabled, int order, long version) {
        District district = districts.findById(id).filter(value -> code.equals(value.cityCode()))
                .orElseThrow(() -> new ResourceNotFoundException("行政区不存在"));
        AggregateVersions.require(district, version);
        district.rename(name);
        district.setEnabled(enabled);
        district.reorder(order);
        District saved = districts.save(district);
        audit.record(actors.resolve(), "region", "DISTRICT_UPDATED", "DISTRICT", id.toString(), code,
                null, Map.of("enabled", enabled, "version", saved.version()));
        return reads.district(code, id);
    }

    /** 删除已停用且没有行政区或外部业务引用的城市；外键冲突回滚审计与删除。 */
    public void deleteCity(CityCode code, long version, String reason) {
        City city = cities.findForDeletionByCode(code).orElseThrow(() -> new ResourceNotFoundException("城市不存在"));
        AggregateVersions.require(city, version);
        city.requireDisabledForDeletion();
        if (districts.existsByCityCode(code)) {
            throw new ConflictException("城市下仍有行政区，请先删除行政区");
        }
        ForeignKeyConflict.run(() -> cities.delete(city), "城市仍存在关联业务数据，无法删除");
        audit.record(actors.resolve(), "region", "CITY_DELETED", "CITY", code.value(), code, reason,
                Map.of("version", version, "code", code.value()));
    }

    /** 先限定路径城市，再对已停用行政区执行版本与档案引用检查。 */
    public void deleteDistrict(CityCode city, UUID id, long version, String reason) {
        District district = districts.findForDeletionByIdAndCityCode(id, city)
                .orElseThrow(() -> new ResourceNotFoundException("行政区不存在"));
        AggregateVersions.require(district, version);
        district.requireDisabledForDeletion();
        ForeignKeyConflict.run(() -> districts.delete(district), "行政区仍被档案引用，无法删除");
        audit.record(actors.resolve(), "region", "DISTRICT_DELETED", "DISTRICT", id.toString(), city, reason,
                Map.of("version", version, "code", district.code()));
    }

    private City saveCity(CityCode code, City city) {
        if (cities.domainHeldByAnotherCity(code, city.siteDomain())) {
            throw new ConflictException("站点域名已被其他城市使用");
        }
        return cities.save(city);
    }

    private City city(CityCode code) {
        return cities.findById(code).orElseThrow(() -> new ResourceNotFoundException("城市不存在"));
    }
}
