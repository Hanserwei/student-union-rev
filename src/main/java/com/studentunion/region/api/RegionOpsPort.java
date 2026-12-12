package com.studentunion.region.api;

import java.util.List;

import com.studentunion.region.CitySummary;
import com.studentunion.shared.domain.CurrentUser;

/** 为运营入口提供全站目录统计与按当前站内身份授权的审核城市目录。 */
public interface RegionOpsPort {

    /** 向管理员返回全站城市与行政区的总数和启用数。 */
    RegionStatsSnapshot stats();

    /**
     * 查询当前操作者获准审核的启用城市。管理员可审核全部启用城市，审核员按有效分城筛选。
     *
     * @param actor 本次认证的站内操作者
     * @return 按站点排序值、城市代码升序排列的城市，无可审核城市时返回空列表
     */
    List<CitySummary> reviewCities(CurrentUser actor);
}
