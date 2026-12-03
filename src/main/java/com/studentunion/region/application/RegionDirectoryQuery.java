package com.studentunion.region.application;

import java.util.List;

import org.springframework.stereotype.Service;

import com.studentunion.region.CitySummary;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 从同一次数据库读取中解析地区面板的选中城市，避免切换状态与目录不一致。 */
@Service
public class RegionDirectoryQuery {

    private final RegionQueryPort regions;

    RegionDirectoryQuery(RegionQueryPort regions) {
        this.regions = regions;
    }

    /**
     * 返回按配置排序的已启用站点及当前站点。
     * @throws ResourceNotFoundException 请求的城市不在开放站点范围内
     */
    public CityDirectory directory(CityCode current) {
        List<CitySummary> cities = regions.enabledCities();
        CitySummary selected = cities.stream().filter(city -> city.cityCode().equals(current.value()))
                .findFirst().orElseThrow(() -> new ResourceNotFoundException("城市未开放"));
        return new CityDirectory(selected, cities);
    }
}
