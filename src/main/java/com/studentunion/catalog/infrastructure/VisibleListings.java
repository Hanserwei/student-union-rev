package com.studentunion.catalog.infrastructure;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.studentunion.region.DistrictSummary;
import com.studentunion.shared.domain.CityCode;

/** 城市档案可见范围及同一事务中的行政区名称快照。 */
public final class VisibleListings {

    // 分页、命中总数、子实体、专区计数及旧编号解析均以同一个发布与审核条件收敛。
    static final String PUBLISHED = "l.publish_status = 'PUBLISHED' AND l.compliance_status = 'VERIFIED'";
    static final String FROM = " FROM listing l WHERE l.city_code = :city AND " + PUBLISHED + " ";

    private final String city;
    private final Map<UUID, DistrictSummary> districts;

    /** 只接受经地区端口确认启用的城市；停用的行政区名称仍可解释已发布的历史档案。 */
    public VisibleListings(CityCode city, List<DistrictSummary> districts) {
        this.city = city.value();
        this.districts = districts.stream().collect(Collectors.toUnmodifiableMap(DistrictSummary::id, Function.identity()));
    }

    String city() {
        return city;
    }

    DistrictSummary district(UUID id) {
        return Objects.requireNonNull(districts.get(id), "档案所属行政区应存在于同城快照中");
    }

    List<DistrictSummary> districts() {
        return List.copyOf(districts.values());
    }
}
