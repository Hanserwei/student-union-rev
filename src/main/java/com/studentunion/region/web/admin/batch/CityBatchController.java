package com.studentunion.region.web.admin.batch;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.region.application.admin.RegionAdminService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.CityCode;

/** 城市批量写入使用正文中的各站点编码，允许同一批次操作多个城市。 */
@RestController
@RequestMapping("/api/v1/admin/regions/cities")
class CityBatchController {
    private final BatchExecutionSupport batches;
    private final RegionAdminService regions;

    CityBatchController(BatchExecutionSupport batches, RegionAdminService regions) {
        this.batches = batches;
        this.regions = regions;
    }

    @PostMapping("/batch-status")
    @Operation(operationId = "batchChangeAdminCityStatus", summary = "按城市代码批量启停站点")
    BatchOperationResult status(@Valid @RequestBody CityBatchStatusRequest request) {
        List<VersionedTarget<String>> targets = request.items().stream().map(CityBatchTarget::target).toList();
        return batches.execute(targets, (code, version) -> regions.status(new CityCode(code), request.enabled(), version, null).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminCities", summary = "批量删除已停用且无关联的站点")
    BatchOperationResult delete(@Valid @RequestBody CityBatchDeleteRequest request) {
        List<VersionedTarget<String>> targets = request.items().stream().map(CityBatchTarget::target).toList();
        return batches.delete(targets, (code, version) -> regions.deleteCity(new CityCode(code), version, request.reason()));
    }
}
