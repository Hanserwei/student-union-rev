package com.studentunion.media;

import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;

/** 报告提交与审核用的私有凭证端口。调用方必须传入服务端确认的报告及主体标识。 */
public interface ReviewEvidencePort {

    /**
     * 在提交事务中一次性认领同城凭证。调用方负责确认报告归属地，有请求上下文时一并校验路由城市。
     * 无权认领、过期或已绑定时拒绝整个操作；已知报告所在城市的调用方应使用显式城市重载。
     */
    void bindToReport(UUID reportId, List<ReviewEvidenceClaim> claims, @Nullable UUID uploaderUserId);

    /** 显式携带服务端解析的报告所在地，适用于无 Servlet 上下文的提交用例。 */
    void bindToReport(UUID reportId, List<ReviewEvidenceClaim> claims, @Nullable UUID uploaderUserId, CityCode city);

    /** 仅返回授权审核范围内该城市、该报告的有效凭证。拒绝访问时保留独立审计记录。 */
    List<ReviewEvidenceSummary> listReportEvidencesForReviewer(UUID reportId, CurrentUser actor, CityCode cityCode);
}
