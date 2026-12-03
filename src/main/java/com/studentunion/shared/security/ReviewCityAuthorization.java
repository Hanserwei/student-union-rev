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

/** 报告审核与私有凭证共用的服务端城市授权。审核员只可处理分配城市，管理员可处理各城市。 */
@ConfigurationProperties("app.review")
public record ReviewCityAuthorization(@DefaultValue Map<UUID, Set<String>> reviewerCities) {

    /** 固化授权快照并在应用启动时检查配置中的每个城市代码。 */
    public ReviewCityAuthorization {
        reviewerCities = reviewerCities.entrySet().stream().collect(Collectors.toUnmodifiableMap(
                Map.Entry::getKey, entry -> entry.getValue().stream().map(CityCode::new).map(CityCode::value)
                        .collect(Collectors.toUnmodifiableSet())));
    }

    /** 核对服务端主体的审核角色与城市分配，调用方仍须将目标对象限定在同一城市。 */
    public boolean mayReview(CurrentUser actor, CityCode city) {
        if (!actor.hasAnyRole(ActorRole.REVIEWER, ActorRole.ADMIN)) {
            return false;
        }
        return actor.hasRole(ActorRole.ADMIN)
                || reviewerCities.getOrDefault(UUID.fromString(actor.principalId()), Set.of()).contains(city.value());
    }
}
