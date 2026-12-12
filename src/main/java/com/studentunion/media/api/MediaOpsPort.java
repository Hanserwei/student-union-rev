package com.studentunion.media.api;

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
 * 管理员的凭证运维入口。查询省略城市时覆盖全站，写入须提供当前操作者及 1 至 500 个字符的非空白审计原因。
 */
public interface MediaOpsPort {
    /** 返回指定城市或全站的任务积压、待销毁量及最近一日拒绝访问量。 */
    MediaStatsSnapshot stats(@Nullable CityCode city);

    /** 按更新时间和任务标识倒序分页返回失败任务，不含凭证内容。 */
    PageResult<MediaJobBrief> failedJobs(@Nullable CityCode city, PageQuery page);

    /**
     * 重置失败任务的尝试次数并返回重新排队后的任务摘要。
     * @throws ForbiddenException 操作者与当前管理员不符
     * @throws BusinessException 审计原因无效
     * @throws ResourceNotFoundException 任务不存在
     * @throws ConflictException 任务未失败、凭证已到期或已销毁
     */
    MediaJobBrief retryJob(UUID jobId, String reason, CurrentUser actor);

    /**
     * 逐份清理全站到期凭证，按 includeOrphans 决定是否继续清理超时未认领凭证，返回实际销毁数及剩余提示。
     * @throws ForbiddenException 操作者与当前管理员不符
     * @throws BusinessException 审计原因无效
     * @throws IllegalArgumentException 每类队列独立使用的 limit 超出 1 至 200
     */
    MediaPurgeSnapshot purgeExpired(int limit, boolean includeOrphans, String reason, CurrentUser actor);
}
