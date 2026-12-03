package com.studentunion.incentive.application.activity;

import java.util.UUID;

import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 会员活动只读用例，两种视图共享发布状态和有效时段。 */
public interface ActivityQueries {
    /** 按运营排序、开始时间和标识读取当前有效的活动。 */
    PageResult<ActivityCard> list(PageQuery page);

    /**
     * 读取指定活动的会员可见正文。
     * @throws ResourceNotFoundException 活动不存在或当前不可见
     */
    ActivityDetail detail(UUID id);
}
