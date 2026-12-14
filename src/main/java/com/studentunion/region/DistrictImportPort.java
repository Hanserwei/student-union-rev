package com.studentunion.region;

import java.util.List;
import java.util.UUID;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;

/** 由地区模块维护新建、停用和同城唯一性边界，调用方不可直接写入地区表。 */
public interface DistrictImportPort {
    /** 按编码补齐缺项，返回本次可用的启用区。预检只分配内存标识，不恢复停用区。 */
    List<DistrictSummary> resolve(CityCode city, List<DistrictSeed> seeds, boolean dryRun);

    /**
     * 在正式保存前对已解析的同城行政区与站点加共享锁，直到本行事务提交。预检生成的标识不得传入。
     * @throws BusinessException 城市或行政区已停用、删除或归属不匹配
     */
    void lockEnabledDistrict(CityCode city, UUID districtId);
}
