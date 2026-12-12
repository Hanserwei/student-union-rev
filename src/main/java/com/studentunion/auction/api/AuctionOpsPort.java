package com.studentunion.auction.api;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 竞拍运营入口。写操作使用管理员实际读取的场次版本和经服务端认证的操作者。 */
public interface AuctionOpsPort {

    /** 返回全站各状态的场次数和仍被冻结的积分，已到实际截止时间的场次单列为待交割。 */
    AuctionStatsSnapshot stats();

    /**
     * 按创建时间倒序分页，状态为 null 时查询全部场次。
     *
     * @throws BusinessException 状态不是 SCHEDULED、ACTIVE、SETTLED 或 CANCELLED
     */
    PageResult<AuctionBrief> listAuctions(@Nullable String status, PageQuery page);

    /**
     * 返回指定场次的时间窗、出价和持仓汇总，供操作前核对版本。
     *
     * @throws ResourceNotFoundException 场次不存在
     */
    AuctionDetailSnapshot auctionDetail(UUID auctionId);

    /**
     * 上架尚未到原定截止时间的待上架场次，返回新状态和版本。
     *
     * @throws ForbiddenException 操作者没有管理员角色
     * @throws ResourceNotFoundException 场次不存在
     * @throws ConflictException 版本已变化或场次已不能上架
     */
    AuctionChangeSnapshot activate(UUID auctionId, long expectedVersion, CurrentUser actor);

    /**
     * 按原版本上架，将人工操作原因与结果一并记入审计。
     * @throws ForbiddenException 操作者不是管理员
     * @throws BusinessException 原因空白或超过 500 字
     * @throws ResourceNotFoundException 场次不存在
     * @throws ConflictException 版本过时或场次不允许上架
     */
    AuctionChangeSnapshot activate(UUID auctionId, long expectedVersion, String reason, CurrentUser actor);

    /**
     * 对已到实际截止时间的场次执行交割，空场也可结算。返回交割后的场次版本。
     *
     * @throws ForbiddenException 操作者没有管理员角色
     * @throws ResourceNotFoundException 场次不存在
     * @throws ConflictException 版本已变化、场次未到期或状态不允许交割
     */
    AuctionChangeSnapshot settleNow(UUID auctionId, long expectedVersion, CurrentUser actor);

    /**
     * 按原版本手动交割，将人工操作原因与结果一并记入审计。
     * @throws ForbiddenException 操作者不是管理员
     * @throws BusinessException 原因空白或超过 500 字
     * @throws ResourceNotFoundException 场次不存在
     * @throws ConflictException 版本过时或场次不允许手动交割
     */
    AuctionChangeSnapshot settleNow(UUID auctionId, long expectedVersion, String reason, CurrentUser actor);

    /**
     * 取消未关闭的场次并全额退回冻结积分，返回新版本和实际退款汇总。
     *
     * @throws ForbiddenException 操作者没有管理员角色
     * @throws BusinessException 取消原因空白或超过 500 个字符
     * @throws ResourceNotFoundException 场次不存在
     * @throws ConflictException 版本已变化、场次已关闭或持仓无法核对
     */
    AuctionCancellationSnapshot cancel(UUID auctionId, long expectedVersion, String reason, CurrentUser actor);
}
