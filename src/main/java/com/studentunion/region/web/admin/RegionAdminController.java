package com.studentunion.region.web.admin;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.region.application.admin.CityProfile;
import com.studentunion.region.application.admin.RegionAdminService;
import com.studentunion.region.application.admin.view.AdminCity;
import com.studentunion.region.application.admin.view.AdminDistrict;
import com.studentunion.region.application.admin.view.AdminRegionStats;
import com.studentunion.region.infrastructure.AdminRegionReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.order.OrderRequest;
import com.studentunion.shared.web.VersionedReasonRequest;

/** 站点运营由管理员完成，操作归属只取显式编码。 */
@RestController
@RequestMapping("/api/v1/admin/regions")
class RegionAdminController {
    private final AdminRegionReader reads;
    private final RegionAdminService writes;

    RegionAdminController(AdminRegionReader reads, RegionAdminService writes) {
        this.reads = reads;
        this.writes = writes;
    }

    @PatchMapping("/cities/order")
    List<AdminCity> reorderAdminCities(@Valid @RequestBody CityOrderRequest request) {
        return writes.reorderCities(request.items());
    }

    @PatchMapping("/cities/{cityCode}/districts/order")
    List<AdminDistrict> reorderAdminDistricts(@PathVariable String cityCode, @Valid @RequestBody OrderRequest request) {
        return writes.reorderDistricts(new CityCode(cityCode), request.items());
    }

    @GetMapping("/stats")
    AdminRegionStats adminRegionStats() {
        return reads.stats();
    }

    @GetMapping("/cities")
    List<AdminCity> cities(@RequestParam @Nullable String cityCode) {
        return reads.cities(cityCode == null ? null : new CityCode(cityCode));
    }

    @PostMapping("/cities")
    @ResponseStatus(HttpStatus.CREATED)
    AdminCity create(@Valid @RequestBody CityCreation request) {
        return writes.createCity(new CityCode(request.code()),
                new CityProfile(request.name(), request.siteDomain(), request.supportContactUrl(), request.sortOrder()),
                request.enabled(), request.expectedVersion());
    }

    @PutMapping("/cities/{cityCode}")
    AdminCity edit(@PathVariable String cityCode, @Valid @RequestBody CityRevision request) {
        return writes.editCity(new CityCode(cityCode),
                new CityProfile(request.name(), request.siteDomain(), request.supportContactUrl(), request.sortOrder()),
                request.expectedVersion());
    }

    @PatchMapping("/cities/{cityCode}/status")
    AdminCity changeCityStatus(@PathVariable String cityCode, @Valid @RequestBody CityStatusChange request) {
        return writes.status(new CityCode(cityCode), request.enabled(), request.expectedVersion(), request.reason());
    }

    @GetMapping("/cities/{cityCode}/districts")
    List<AdminDistrict> adminDistricts(@PathVariable String cityCode) {
        return reads.districts(new CityCode(cityCode));
    }

    @PostMapping("/cities/{cityCode}/districts")
    @ResponseStatus(HttpStatus.CREATED)
    AdminDistrict createDistrict(@PathVariable String cityCode, @Valid @RequestBody DistrictCreation request) {
        return writes.createDistrict(new CityCode(cityCode), request.code(), request.name(),
                request.enabled(), request.sortOrder(), request.expectedVersion());
    }

    @PutMapping("/cities/{cityCode}/districts/{districtId}")
    AdminDistrict editDistrict(@PathVariable String cityCode, @PathVariable UUID districtId,
            @Valid @RequestBody DistrictRevision request) {
        return writes.editDistrict(new CityCode(cityCode), districtId, request.name(), request.enabled(),
                request.sortOrder(), request.expectedVersion());
    }

    @DeleteMapping("/cities/{cityCode}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminCity(@PathVariable String cityCode, @Valid @RequestBody VersionedReasonRequest request) {
        writes.deleteCity(new CityCode(cityCode), request.expectedVersion(), request.reason());
    }

    @DeleteMapping("/cities/{cityCode}/districts/{districtId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminDistrict(@PathVariable String cityCode, @PathVariable UUID districtId,
            @Valid @RequestBody VersionedReasonRequest request) {
        writes.deleteDistrict(new CityCode(cityCode), districtId, request.expectedVersion(), request.reason());
    }
}
