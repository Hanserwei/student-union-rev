package com.studentunion.report.api;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;

/**
 * 报告工作台的有限操作。操作者须来自服务端认证，审核城市由原用例逐次授权。
 * 审核通过仍需在 Web 工作台复核凭证并确认成年资格、合法内容和发布授权。
 */
public interface ReportOpsPort {

    /**
     * 返回指定城市的报告运营统计，城市为空时汇总全站。
     * @throws ForbiddenException 当前主体不是管理员
     */
    ReportAdminStatsSnapshot adminStats(@Nullable CityCode city);

    /**
     * 返回授权城市的待审量及 UTC 当日通过量等工作台统计。
     * @throws ForbiddenException 操作者没有本城审核权限
     */
    ReportReviewStatsSnapshot reviewStats(CurrentUser actor, CityCode city);

    /**
     * 按投稿时间正序分页返回本城的待审报告摘要。
     * @throws ForbiddenException 操作者没有本城审核权限
     */
    PageResult<ReportQueueBrief> pendingQueue(CurrentUser actor, CityCode city, PageQuery page);

    /**
     * 返回本城目标报告的脱敏摘要、当前可审阅凭证数和决策版本。
     * @throws ForbiddenException 操作者没有本城审核权限
     * @throws ResourceNotFoundException 本城没有该报告
     */
    ReportReviewSnapshot reviewDetail(CurrentUser actor, CityCode city, UUID reportId);

    /**
     * 驳回指定版本的待审投稿，返回保存后的报告版本。
     * @throws ForbiddenException 操作者没有本城审核权限
     * @throws ResourceNotFoundException 本城没有该报告
     * @throws ConflictException 版本已过期或报告已离开待审状态
     * @throws BusinessException 驳回原因空白或超长
     */
    long rejectReport(CurrentUser actor, CityCode city, UUID reportId, long expectedVersion, String reason);

    /**
     * 撤销指定版本报告的合规结论，同步停止公开并取消置顶。
     * @throws ForbiddenException 操作者没有本城审核权限
     * @throws ResourceNotFoundException 本城没有该报告
     * @throws ConflictException 版本已过期或报告没有有效合规结论
     * @throws BusinessException 撤销原因空白或超长
     */
    void revokeReport(CurrentUser actor, CityCode city, UUID reportId, long expectedVersion, String reason);

    /**
     * 管理员调整公开报告的置顶标志并取得新版本，指定城市代码时核对归属。
     * @throws ForbiddenException 操作者不是管理员
     * @throws IllegalArgumentException 提供的城市代码格式不合法
     * @throws ResourceNotFoundException 指定范围内没有该报告
     * @throws ConflictException 版本已过期或报告已失去公开资格
     */
    ReportPinSnapshot pinReport(UUID reportId, boolean pinned, long expectedVersion, @Nullable String cityCode,
            CurrentUser actor);
}
