package com.studentunion.shared.security;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;

/** 静态审核城市分配配置，当前请求的授权由 {@link ReviewCityAuthorizer} 统一决策。 */
@ConfigurationProperties("app.review")
public record ReviewCityAuthorization(@DefaultValue Map<UUID, Set<String>> reviewerCities) {

    /** 固化授权快照并在应用启动时检查配置中的每个城市代码。 */
    public ReviewCityAuthorization {
        reviewerCities = reviewerCities.entrySet().stream().collect(Collectors.toUnmodifiableMap(
                Map.Entry::getKey, entry -> entry.getValue().stream().map(CityCode::new).map(CityCode::value)
                        .collect(Collectors.toUnmodifiableSet())));
    }

    /**
     * 仅计算历史静态配置，保留旧调用兼容性。
     * @deprecated 业务读写应使用 {@link ReviewCityAuthorizer} 核对动态分配与站点启用状态。
     */
    @Deprecated(forRemoval = false)
    public boolean mayReview(CurrentUser actor, CityCode city) {
        if (!actor.hasAnyRole(ActorRole.REVIEWER, ActorRole.ADMIN)) {
            return false;
        }
        return actor.hasRole(ActorRole.ADMIN)
                || reviewerCities.getOrDefault(UUID.fromString(actor.principalId()), Set.of()).contains(city.value());
    }
}
