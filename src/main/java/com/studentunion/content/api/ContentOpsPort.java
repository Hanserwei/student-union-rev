package com.studentunion.content.api;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

/**
 * 管理员的内容运营入口。查询省略城市时覆盖全部范围，写入按标识定位，传入城市时额外核对归属。
 * 写入需回传已读版本，成功后返回实际保存的版本，操作者取自当前认证上下文。
 */
public interface ContentOpsPort {
    /** 返回全站或指定城市的工作台统计，通知和问答计入适用的全站条目。 */
    ContentStatsSnapshot stats(@Nullable CityCode city);

    /** 按展示顺序分页返回启用及停用的通知，指定城市时仅返回归属该城的通知。 */
    PageResult<ContentItemBrief> listNotices(@Nullable CityCode city, PageQuery page);

    /**
     * 切换通知的启用开关，保留原展示时间窗。
     * @throws ResourceNotFoundException 通知不存在或不属于指定城市
     * @throws ConflictException 已读版本过期
     */
    ContentChangeSnapshot setNoticeEnabled(UUID id, @Nullable String cityCode, long expectedVersion, boolean enabled);

    /** 按置顶优先顺序分页返回所有发布状态的公告。 */
    PageResult<ContentItemBrief> listAnnouncements(@Nullable CityCode city, PageQuery page);

    /**
     * 以服务端当前时刻发布公告，并在同一事务登记发布事件。
     * @throws ResourceNotFoundException 公告不存在或不属于指定城市
     * @throws ConflictException 已读版本过期
     */
    ContentChangeSnapshot publishAnnouncement(UUID id, @Nullable String cityCode, long expectedVersion);

    /**
     * 下架公告并保留原生效时刻。
     * @throws ResourceNotFoundException 公告不存在或不属于指定城市
     * @throws ConflictException 已读版本过期
     */
    ContentChangeSnapshot unpublishAnnouncement(UUID id, @Nullable String cityCode, long expectedVersion);

    /**
     * 置顶时追加到同一范围的末尾，取消置顶时保留序号。
     * @throws ResourceNotFoundException 公告不存在或不属于指定城市
     * @throws ConflictException 已读版本过期
     */
    ContentChangeSnapshot pinAnnouncement(UUID id, @Nullable String cityCode, long expectedVersion, boolean pinned);

    /** 按最后修改时间倒序分页返回所有发布状态的娱乐文章。 */
    PageResult<ContentItemBrief> listEntertainments(@Nullable CityCode city, PageQuery page);

    /**
     * 以服务端当前时刻发布娱乐文章。
     * @throws ResourceNotFoundException 文章不存在或不属于指定城市
     * @throws ConflictException 已读版本过期
     */
    ContentChangeSnapshot publishEntertainment(UUID id, @Nullable String cityCode, long expectedVersion);

    /**
     * 下架娱乐文章并保留原生效时刻。
     * @throws ResourceNotFoundException 文章不存在或不属于指定城市
     * @throws ConflictException 已读版本过期
     */
    ContentChangeSnapshot unpublishEntertainment(UUID id, @Nullable String cityCode, long expectedVersion);

    /**
     * 按文章标识切换精选，保留发布状态及原生效时刻。
     * @throws ResourceNotFoundException 文章不存在
     * @throws ConflictException 已读版本过期
     */
    ContentChangeSnapshot featureEntertainment(UUID id, long expectedVersion, boolean featured);
}
