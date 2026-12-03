package com.studentunion.shared.security;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ForbiddenException;

/** 动态与静态分配取并集，生产完成授权迁移后可清空静态配置。停用站点立即退出所有人的审核范围。 */
@Component
public final class ReviewCityAuthorizer {
    private final ReviewCityAuthorization configured;
    private final ObjectProvider<ReviewerCityGrantLookup> dynamic;
    private final ReviewCityDirectory directory;

    ReviewCityAuthorizer(ReviewCityAuthorization configured, ObjectProvider<ReviewerCityGrantLookup> dynamic,
            ReviewCityDirectory directory) {
        this.configured = configured;
        this.dynamic = dynamic;
        this.directory = directory;
    }

    /** 检查服务端角色和城市分配。目标对象的同城归属由各用例单独核对。 */
    public boolean mayReview(CurrentUser actor, CityCode city) {
        return grantedCities(actor).contains(city);
    }

    /**
     * 在读取城市统计、对象及其私有材料之前校验城市范围。
     * @throws ForbiddenException 用户缺少本城的有效审核权限
     */
    public void requireReview(CurrentUser actor, CityCode city) {
        if (!mayReview(actor, city)) {
            throw new ForbiddenException("当前主体没有本城审核权限");
        }
    }

    /** 返回实际可审核的启用城市，管理员可处理全部启用站点。 */
    public Set<CityCode> grantedCities(CurrentUser actor) {
        if (actor.hasRole(ActorRole.ADMIN)) {
            return directory.enabledCities();
        }
        if (!actor.hasRole(ActorRole.REVIEWER)) {
            return Set.of();
        }
        UUID id = UUID.fromString(Objects.requireNonNull(actor.principalId()));
        Set<CityCode> grants = new HashSet<>();
        configured.reviewerCities().getOrDefault(id, Set.of()).forEach(code -> grants.add(new CityCode(code)));
        // 静态配置仍代表有效授权，部署动态分配后可逐城迁移；查询出错必须中断，不能假装授权成功。
        @Nullable ReviewerCityGrantLookup lookup = dynamic.getIfAvailable();
        if (lookup != null) {
            lookup.grantedCities(id).forEach(code -> grants.add(new CityCode(code)));
        }
        grants.retainAll(directory.enabledCities());
        return Set.copyOf(grants);
    }
}
