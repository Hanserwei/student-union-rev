package com.studentunion.telegrambot.handler.review.query;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.PublishedListingRef;
import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogListingSnapshot;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.report.api.ReportQueueBrief;
import com.studentunion.report.api.ReportReviewSnapshot;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.ReviewCityAuthorizer;

/** 在当次审核授权内定位命令中的 UUID，供审核摘要与管理员报告置顶共用。 */
@Component
public final class ReviewQueryService {
    private final ReviewCityAuthorizer authorization;
    private final ReportOpsPort reports;
    private final CatalogOpsPort catalog;
    private final PublicListingLookup published;

    /** 公开档案端口只用于识别已核验的公开目标，不能替代审核授权或提供管理版本。 */
    public ReviewQueryService(ReviewCityAuthorizer authorization, ReportOpsPort reports,
            CatalogOpsPort catalog, PublicListingLookup published) {
        this.authorization = authorization;
        this.reports = reports;
        this.catalog = catalog;
        this.published = published;
    }

    /**
     * 仅在获准的城市中查找，只有目标缺失时才继续下一城，授权失效立即终止。
     * @throws ForbiddenException 没有有效审核城市
     * @throws ResourceNotFoundException 所有授权城市均无此报告
     */
    public ReviewReport report(CurrentUser actor, UUID id) {
        for (CityCode city : cities(actor)) {
            try {
                return report(actor, city, id);
            } catch (ResourceNotFoundException missing) {
                // 命令只有报告标识，不能用未授权的全站查询反推城市。
            }
        }
        throw new ResourceNotFoundException("审核范围内没有该报告");
    }

    /**
     * 按按钮的原城市刷新摘要，不能在失去授权时切换其他城市。
     * @throws ForbiddenException 本城授权已失效
     * @throws ResourceNotFoundException 目标不在本城
     */
    public ReviewReport report(CurrentUser actor, CityCode city, UUID id) {
        authorization.requireReview(actor, city);
        ReportReviewSnapshot detail = reports.reviewDetail(actor, city, id);
        if (!id.equals(detail.reportId())) {
            throw new ResourceNotFoundException("本城没有该报告");
        }
        return new ReviewReport(city, detail);
    }

    /**
     * 对话、翻页及写入前均按当前站点及账号授权复核。
     * @throws ForbiddenException 本城授权已失效
     */
    public void requireCity(CurrentUser actor, CityCode city) {
        authorization.requireReview(actor, city);
    }

    /**
     * 按城市代码稳定排列当前授权范围，不跨更新缓存。
     * @throws ForbiddenException 当前没有可审核的城市
     */
    public List<CityCode> cities(CurrentUser actor) {
        List<CityCode> cities = authorization.grantedCities(actor).stream()
                .sorted(Comparator.comparing(CityCode::value)).toList();
        if (cities.isEmpty()) {
            throw new ForbiddenException("当前账号没有可审核的城市");
        }
        return cities;
    }

    /**
     * 详情端口没有投稿时刻，仅对待审报告从同城队列补齐，超出分页范围则留空。
     * @throws ForbiddenException 读取队列时原城市授权已失效
     */
    public Optional<Instant> submittedAt(CurrentUser actor, ReviewReport report) {
        if (!"PENDING_REVIEW".equals(report.detail().reviewStatus())) {
            return Optional.empty();
        }
        return findInQueue(page -> reports.pendingQueue(actor, report.city(), page),
                (ReportQueueBrief row) -> row.reportId().equals(report.detail().reportId()))
                .map(ReportQueueBrief::createdAt);
    }

    /**
     * 队列按钮指定原城市，直接输入 UUID 时仅在当前获准的城市中定位。
     * 普通审核员使用待核验队列与公开引用，绝不调用管理员详情。
     * @throws ForbiddenException 城市授权无效
     * @throws ResourceNotFoundException 目标不在允许读取的范围内
     */
    public ReviewListing listing(CurrentUser actor, UUID id, @Nullable CityCode selected) {
        List<CityCode> scope;
        if (selected == null) {
            scope = cities(actor);
        } else {
            requireCity(actor, selected);
            scope = List.of(selected);
        }

        if (actor.hasRole(ActorRole.ADMIN)) {
            return adminListing(actor, scope, id);
        }
        Optional<PublishedListingRef> visible = published.findPublishedById(id);
        if (visible.isPresent()) {
            PublishedListingRef item = visible.orElseThrow();
            if (!scope.contains(item.cityCode()) || !id.equals(item.listingId())) {
                throw missingListing();
            }
            requireCity(actor, item.cityCode());
            return ReviewListing.from(item);
        }
        for (CityCode city : scope) {
            requireCity(actor, city);
            Optional<CatalogListingBrief> pending = findInQueue(page -> catalog.reviewQueue(actor, city, page),
                    (CatalogListingBrief row) -> id.equals(row.id()) && city.value().equals(row.cityCode()));
            if (pending.isPresent()) {
                return ReviewListing.from(pending.orElseThrow());
            }
        }
        throw missingListing();
    }

    /**
     * 普通审核员从 Web 读到版本后，提交前再次核对公开且已核验的事实，版本仍由写端口最终校验。
     * @throws ForbiddenException 原城市授权已失效
     * @throws ResourceNotFoundException 该档案已离开原城市的公开范围
     */
    public void requirePublished(CurrentUser actor, CityCode city, UUID id) {
        requireCity(actor, city);
        published.findPublishedById(id)
                .filter(item -> city.equals(item.cityCode()) && id.equals(item.listingId()))
                .orElseThrow(ReviewQueryService::missingListing);
    }

    /** 每次管理查询都明确传入授权城市，即便管理员也不回退至跨城详情。 */
    private ReviewListing adminListing(CurrentUser actor, List<CityCode> scope, UUID id) {
        for (CityCode city : scope) {
            requireCity(actor, city);
            try {
                CatalogListingSnapshot item = catalog.listingDetail(id, city);
                if (city.value().equals(item.cityCode()) && id.equals(item.id())) {
                    return ReviewListing.from(item);
                }
            } catch (ResourceNotFoundException missing) {
                // 管理详情按城市约束归属，目标不在本城时才尝试下一个已授权城市。
            }
        }
        throw missingListing();
    }

    private static ResourceNotFoundException missingListing() {
        return new ResourceNotFoundException("审核范围内没有该档案");
    }

    /** 仅在没有按标识查询的端口时按最大页长读取，找到即停，绝不突破共享分页上限。 */
    private static <T> Optional<T> findInQueue(Function<PageQuery, PageResult<T>> fetch, Predicate<T> matches) {
        for (int index = 0; (long) index * PageQuery.MAX_SIZE <= PageQuery.MAX_OFFSET; index++) {
            PageResult<T> page = fetch.apply(PageQuery.of(index, PageQuery.MAX_SIZE));
            Optional<T> target = page.items().stream().filter(matches).findFirst();
            if (target.isPresent() || !page.hasNext()) {
                return target;
            }
        }
        return Optional.empty();
    }
}
