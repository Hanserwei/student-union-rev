package com.studentunion.region.application;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.region.DistrictImportPort;
import com.studentunion.region.DistrictSeed;
import com.studentunion.region.DistrictSummary;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.region.domain.District;
import com.studentunion.region.domain.DistrictRepository;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;

/** 已有编码包含停用区，只有启用区能成为新草稿的引用目标。 */
@Service
class DistrictImportService implements DistrictImportPort {
    private final DistrictRepository districts;
    private final RegionQueryPort regions;

    DistrictImportService(DistrictRepository districts, RegionQueryPort regions) {
        this.districts = districts;
        this.regions = regions;
    }

    /** 由调用方的字典事务统一提交，模拟和写入都经过行政区构造器。 */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<DistrictSummary> resolve(CityCode city, List<DistrictSeed> seeds, boolean dryRun) {
        Set<String> known = regions.districtNames(city).stream().map(DistrictSummary::code).collect(Collectors.toSet());
        var result = new ArrayList<>(regions.enabledDistricts(city));
        for (DistrictSeed seed : seeds) {
            if (known.add(seed.code())) {
                UUID id = UUID.randomUUID();
                var district = new District(id, city, seed.code(), seed.name(), true, seed.sortOrder());
                if (!dryRun)
                    districts.save(district);
                result.add(new DistrictSummary(id, seed.code(), seed.name()));
            }
        }
        return List.copyOf(result);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockEnabledDistrict(CityCode city, UUID districtId) {
        if (districts.lockEnabledDistrict(city, districtId).isEmpty()) {
            throw new BusinessException("城市或行政区已停用或不存在，请核对同城启用行政区");
        }
    }
}
