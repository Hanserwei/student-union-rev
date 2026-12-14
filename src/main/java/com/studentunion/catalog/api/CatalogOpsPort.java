package com.studentunion.catalog.api;

import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;

/**
 * 档案及专区运营入口。管理查询使用当前认证主体，显式操作者须来自服务端认证。
 * 审核操作限定授权城市，核验通过必须在 Web 工作台查看实拍并完成人工确认。
 */
public interface CatalogOpsPort {

    /**
     * 返回指定城市的档案和专区统计，城市为空时汇总全站。
     * @throws ForbiddenException 当前主体不是管理员
     */
    CatalogAdminStatsSnapshot adminStats(@Nullable CityCode city);

    /**
     * 返回本城待核验、已核验未发布及已撤销的档案数量。
     * @throws ForbiddenException 操作者没有本城审核权限
     */
    CatalogReviewStatsSnapshot reviewStats(CurrentUser actor, CityCode city);

    /**
     * 按最近修改时间倒序列出档案。城市为空时查全站，关键词为空时不限编号、花名或地标。
     * @throws ForbiddenException 当前主体不是管理员
     * @throws BusinessException 提供的关键词去除首尾空白后不在 1 至 80 字范围内
     */
    PageResult<CatalogListingBrief> searchListings(@Nullable CityCode city, @Nullable String query, PageQuery page);

    /**
     * 按同城当前编号区分大小写查找，未命中返回空，不解析历史别名。
     * @throws ForbiddenException 当前主体不是管理员
     */
    Optional<CatalogListingBrief> listingByCode(CityCode city, String displayCode);

    /**
     * 按原城市和稳定标识刷新专区摘要，不存在或不属于该城市时返回空。
     * @throws ForbiddenException 当前主体不是管理员
     */
    Optional<CatalogCollectionBrief> collection(CityCode city, UUID id);

    /**
     * 返回档案的运营状态、实拍数量及版本，指定城市时同时核对归属。
     * @throws ForbiddenException 当前主体不是管理员
     * @throws ResourceNotFoundException 指定范围内没有该档案
     */
    CatalogListingSnapshot listingDetail(UUID listingId, @Nullable CityCode city);

    /**
     * 更新营业状态并返回保存后的版本和发布、核验状态。指定城市时核对归属。
     * @throws ForbiddenException 操作者不是管理员
     * @throws ResourceNotFoundException 指定范围内没有该档案
     * @throws ConflictException 档案版本已过期
     */
    CatalogListingChange changeAvailability(UUID listingId, long expectedVersion, AvailabilityStatus status,
            @Nullable CityCode city, CurrentUser actor);

    /**
     * 发布已有有效核验结论的档案并返回保存结果。指定城市时核对归属。
     * @throws ForbiddenException 操作者不是管理员
     * @throws ResourceNotFoundException 指定范围内没有该档案
     * @throws ConflictException 档案版本已过期或未满足发布条件
     */
    CatalogListingChange publishListing(UUID listingId, long expectedVersion, @Nullable CityCode city,
            CurrentUser actor);

    /**
     * 按原因下架档案并返回保留核验结论的保存结果。指定城市时核对归属。
     * @throws ForbiddenException 操作者不是管理员
     * @throws BusinessException 下架原因空白
     * @throws ResourceNotFoundException 指定范围内没有该档案
     * @throws ConflictException 档案版本已过期
     */
    CatalogListingChange unpublishListing(UUID listingId, long expectedVersion, String reason,
            @Nullable CityCode city, CurrentUser actor);

    /**
     * 分页返回授权城市内当前处于 PENDING 的档案，包含可供定位的版本。
     * @throws ForbiddenException 操作者没有本城审核权限
     */
    PageResult<CatalogListingBrief> reviewQueue(CurrentUser actor, CityCode city, PageQuery page);

    /**
     * 撤销本城档案的核验并同步下架，返回保存后的版本和状态。
     * @throws ForbiddenException 操作者没有本城审核权限
     * @throws BusinessException 撤销原因空白
     * @throws ResourceNotFoundException 本城没有该档案
     * @throws ConflictException 档案版本已过期
     */
    CatalogListingChange revokeListingVerification(CurrentUser actor, CityCode city, UUID listingId,
            long expectedVersion, String reason);

    /**
     * 分页返回所有发布状态的专区，城市为空时查全站。
     * @throws ForbiddenException 当前主体不是管理员
     */
    PageResult<CatalogCollectionBrief> listCollections(@Nullable CityCode city, PageQuery page);

    /**
     * 发布或下架专区并返回最新摘要，提供城市代码时核对归属。成员档案仍需各自具备公开资格。
     * @throws ForbiddenException 操作者不是管理员
     * @throws IllegalArgumentException 提供的城市代码格式不合法
     * @throws ResourceNotFoundException 指定范围内没有该专区
     * @throws ConflictException 专区版本已过期
     */
    CatalogCollectionBrief setCollectionPublished(UUID id, long expectedVersion, boolean published,
            @Nullable String cityCode, CurrentUser actor);

    /**
     * 按同城 UUID 直接读取待核验摘要，其他状态或未找到时返回空。
     * @throws ForbiddenException 当前审核员没有该城权限
     */
    Optional<CatalogListingBrief> pendingListing(CurrentUser actor, CityCode city, UUID id);
}
