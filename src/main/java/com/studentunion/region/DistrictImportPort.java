package com.studentunion.region;

import java.util.List;

import com.studentunion.shared.domain.CityCode;

/** 由地区模块维护新建、停用和同城唯一性边界，调用方不可直接写入地区表。 */
public interface DistrictImportPort {
    /** 按编码补齐缺项，返回本次可用的启用区。预检只分配内存标识，不恢复停用区。 */
    List<DistrictSummary> resolve(CityCode city, List<DistrictSeed> seeds, boolean dryRun);
}
