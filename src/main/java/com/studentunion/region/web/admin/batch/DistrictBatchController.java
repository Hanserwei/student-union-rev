package com.studentunion.region.web.admin.batch;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.region.application.admin.RegionAdminService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.web.batch.BatchReasonRequest;

/** 行政区的上级城市由路径指定，在每个业务事务中核对目标归属。 */
@RestController
@RequestMapping("/api/v1/admin/regions/cities/{cityCode}/districts")
class DistrictBatchController {
    private final BatchExecutionSupport batches;
    private final RegionAdminService regions;

    DistrictBatchController(BatchExecutionSupport batches, RegionAdminService regions) {
        this.batches = batches;
        this.regions = regions;
    }

    @PostMapping("/batch-create")
    @Operation(operationId = "batchCreateAdminDistricts", summary = "批量追加同城行政区")
    BatchOperationResult create(@PathVariable String cityCode, @Valid @RequestBody DistrictBatchCreateRequest request) {
        var city = new CityCode(cityCode);
        return batches.create(request.items(), DistrictBatchCreateItem::code, item ->
                regions.createDistrict(city, item.code(), item.name(), !Boolean.FALSE.equals(item.enabled()), null, null).version());
    }

    @PostMapping("/batch-status")
    @Operation(operationId = "batchChangeAdminDistrictStatus", summary = "批量启停同城行政区")
    BatchOperationResult status(@PathVariable String cityCode, @Valid @RequestBody DistrictBatchStatusRequest request) {
        var city = new CityCode(cityCode);
        return batches.execute(request.items(), (id, version) ->
                regions.districtStatus(city, id, request.enabled(), version).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminDistricts", summary = "批量删除已停用且无档案引用的同城行政区")
    BatchOperationResult delete(@PathVariable String cityCode, @Valid @RequestBody BatchReasonRequest request) {
        var city = new CityCode(cityCode);
        return batches.delete(request.items(), (id, version) -> regions.deleteDistrict(city, id, version, request.reason()));
    }
}
