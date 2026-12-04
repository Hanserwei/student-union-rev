package com.studentunion.region;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 跨模块查询城市有效性与行政区归属，站点选取只决定数据范围。 */
public interface RegionQueryPort {

    /** 校验后台稿件的城市归属，已登记的停用城市也可预先编辑。 */
    boolean cityExists(CityCode city);

    /** 返回可切换城市，按配置顺序及代码稳定排列。 */
    List<CitySummary> enabledCities();

    /**
     * 返回指定城市的公开配置。
     * @throws ResourceNotFoundException 城市不存在或已停用
     */
    CitySummary requireEnabledCity(CityCode city);

    /**
     * 返回当前已启用城市的行政区，按配置顺序及主键稳定排列。
     * @throws ResourceNotFoundException 城市不存在或已停用
     */
    List<DistrictSummary> enabledDistricts(CityCode city);

    /**
     * 查询档案展示和检索所需的同城地名，包含已经停用但仍有历史档案引用的行政区。
     * @throws ResourceNotFoundException 城市不存在或已停用
     */
    List<DistrictSummary> districtNames(CityCode city);

    /** 跨城批量读取历史地名，保留已停用行政区，仅收录所属城市仍然启用的条目。 */
    Map<UUID, String> districtNamesInEnabledCities(Collection<UUID> districtIds);

    /**
     * 校验筛选条件的城市归属，避免泄露其他城市的行政区信息。
     * @throws ResourceNotFoundException 城市不存在或已停用
     * @throws BusinessException 行政区不存在、已停用或不属于该城市，统一返回 400
     */
    DistrictSummary requireEnabledDistrict(CityCode city, UUID id);
}
