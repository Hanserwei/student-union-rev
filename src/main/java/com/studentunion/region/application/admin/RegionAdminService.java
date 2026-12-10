package com.studentunion.region.application.admin;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.region.application.RegionAudit;
import com.studentunion.region.application.admin.view.AdminCity;
import com.studentunion.region.application.admin.view.AdminDistrict;
import com.studentunion.region.domain.City;
import com.studentunion.region.domain.CityRepository;
import com.studentunion.region.domain.District;
import com.studentunion.region.domain.DistrictRepository;
import com.studentunion.region.infrastructure.AdminRegionReader;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.jdbc.ForeignKeyConflict;
import com.studentunion.shared.order.OrderAllocation;
import com.studentunion.shared.order.OrderBatch;
import com.studentunion.shared.order.OrderItem;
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
    private final OrderAllocation orders;

    RegionAdminService(CityRepository cities, DistrictRepository districts, AdminRegionReader reads,
            AdminAuditRecorder audit, CurrentUserResolver actors, OrderAllocation orders) {
        this.cities = cities;
        this.districts = districts;
        this.reads = reads;
        this.audit = audit;
        this.actors = actors;
        this.orders = orders;
    }

    /** 新站点以预分配城市编码插入，重复编码或域名返回冲突。 */
    public AdminCity createCity(CityCode code, CityProfile profile, boolean enabled, @Nullable Long expectedVersion) {
        AggregateVersions.requireNew(expectedVersion);
        int position = orders.resolve(profile.sortOrder(), "region:cities", cities::maxOrder);
        City city = new City(code, profile.name(), profile.siteDomain(), profile.supportContactUrl(), enabled,
                position);
        City saved = saveCity(code, city);
        audit.record(actors.resolve(), RegionAudit.CITY_CREATED, code.value(), code,
                null, Map.of("version", saved.version()));
        return reads.city(code);
    }

    /** 编辑站点资料和排序，启停决策由单独用例留痕。 */
    public AdminCity editCity(CityCode code, CityProfile profile, long expectedVersion) {
        City city = city(code);
        AggregateVersions.require(city, expectedVersion);
        city.configure(profile.name(), profile.siteDomain(), profile.supportContactUrl());
        if (profile.sortOrder() != null) {
            city.reorder(profile.sortOrder());
        }
        City saved = saveCity(code, city);
        audit.record(actors.resolve(), RegionAudit.CITY_UPDATED, code.value(), code,
                null, Map.of("version", saved.version()));
        return reads.city(code);
    }

    /** 状态变更和审计共享事务，批量启停仅登记目标状态和版本，单条启停另存操作者提供的原因。 */
    public AdminCity status(CityCode code, boolean enabled, long expectedVersion, @Nullable String reason) {
        City city = city(code);
        AggregateVersions.require(city, expectedVersion);
        city.setEnabled(enabled);
        City saved = cities.save(city);
        audit.record(actors.resolve(), RegionAudit.CITY_STATUS_CHANGED, code.value(), code,
                reason, Map.of("enabled", enabled, "version", saved.version()));
        return reads.city(code);
    }

    /** 已停用站点仍可维护行政区，以便重新启用前完成配置。 */
    public AdminDistrict createDistrict(CityCode code, String districtCode, String name, boolean enabled,
            @Nullable Integer order,
            @Nullable Long expectedVersion) {
        AggregateVersions.requireNew(expectedVersion);
        city(code);
        UUID id = UUID.randomUUID();
        int position = orders.resolve(order, "region:districts:" + code.value(), () -> districts.maxOrder(code));
        District district = districts.save(new District(id, code, districtCode, name, enabled, position));
        audit.record(actors.resolve(), RegionAudit.DISTRICT_CREATED, id.toString(), code,
                null, Map.of("version", district.version()));
        return reads.district(code, id);
    }

    /** 异城行政区与不存在的行政区统一返回 404，先核归属再判断版本。 */
    public AdminDistrict editDistrict(CityCode code, UUID id, String name, boolean enabled, @Nullable Integer order,
            long version) {
        District district = district(code, id);
        AggregateVersions.require(district, version);
        district.rename(name);
        district.setEnabled(enabled);
        if (order != null) {
            district.reorder(order);
        }
        return saveDistrict(district, id, enabled, RegionAudit.DISTRICT_UPDATED);
    }

    /**
     * 仅修改路径城市内指定版本的行政区启用状态，返回保留名称和展示位置的最新行政区资料。
     * @throws ResourceNotFoundException 路径城市内没有该行政区
     * @throws ConflictException 已读版本过期
     */
    public AdminDistrict districtStatus(CityCode code, UUID id, boolean enabled, long version) {
        District district = district(code, id);
        AggregateVersions.require(district, version);
        district.setEnabled(enabled);
        return saveDistrict(district, id, enabled, RegionAudit.DISTRICT_STATUS_CHANGED);
    }

    private AdminDistrict saveDistrict(District district, UUID id, boolean enabled, AuditAction action) {
        District saved = districts.save(district);
        audit.record(actors.resolve(), action, id.toString(), saved.cityCode(),
                null, Map.of("enabled", enabled, "version", saved.version()));
        return reads.district(saved.cityCode(), id);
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
        audit.record(actors.resolve(), RegionAudit.CITY_DELETED, code.value(), code, reason,
                Map.of("version", version, "code", code.value()));
    }

    /** 先限定路径城市，再对已停用行政区执行版本与档案引用检查。 */
    public void deleteDistrict(CityCode city, UUID id, long version, String reason) {
        District district = districts.findForDeletionByIdAndCityCode(id, city)
                .orElseThrow(() -> new ResourceNotFoundException("行政区不存在"));
        AggregateVersions.require(district, version);
        district.requireDisabledForDeletion();
        ForeignKeyConflict.run(() -> districts.delete(district), "行政区仍被档案引用，无法删除");
        audit.record(actors.resolve(), RegionAudit.DISTRICT_DELETED, id.toString(), city, reason,
                Map.of("version", version, "code", district.code()));
    }

    /** 原子调整站点面板，成功后返回含新版本的完整目录。 */
    public List<AdminCity> reorderCities(List<CityOrderItem> items) {
        OrderBatch.apply(items, code -> city(new CityCode(code)), City::reorder, cities::save);
        audit.record(actors.resolve(), RegionAudit.CITIES_REORDERED, "global", null, null,
                OrderBatch.auditDetails(items));
        return reads.cities(null);
    }

    /** 行政区必须同属路径城市，任一越界或版本冲突均回滚整批。 */
    public List<AdminDistrict> reorderDistricts(CityCode cityCode, List<OrderItem> items) {
        city(cityCode);
        OrderBatch.apply(items, id -> district(cityCode, id), District::reorder, districts::save);
        audit.record(actors.resolve(), RegionAudit.DISTRICTS_REORDERED, cityCode.value(), cityCode, null,
                OrderBatch.auditDetails(items));
        return reads.districts(cityCode);
    }

    private District district(CityCode code, UUID id) {
        return districts.findById(id).filter(value -> code.equals(value.cityCode()))
                .orElseThrow(() -> new ResourceNotFoundException("行政区不存在"));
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
