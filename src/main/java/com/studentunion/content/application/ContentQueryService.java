package com.studentunion.content.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.content.application.view.FaqView;
import com.studentunion.content.application.view.NoticeView;
import com.studentunion.content.application.view.editorial.AnnouncementCard;
import com.studentunion.content.application.view.editorial.AnnouncementDetail;
import com.studentunion.content.application.view.editorial.EntertainmentChannel;
import com.studentunion.content.application.view.editorial.EntertainmentDetail;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.infrastructure.AnnouncementReader;
import com.studentunion.content.infrastructure.BulletinReader;
import com.studentunion.content.infrastructure.EntertainmentReader;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 每次读取先校验城市。可重复读令分次取得的总数、父记录及从属资料共享可见性快照。 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ContentQueryService {
    private final RegionQueryPort regions;
    private final Clock clock;
    private final BulletinReader bulletins;
    private final AnnouncementReader announcements;
    private final EntertainmentReader entertainment;

    ContentQueryService(RegionQueryPort regions, Clock clock, BulletinReader bulletins,
            AnnouncementReader announcements, EntertainmentReader entertainment) {
        this.regions = regions;
        this.clock = clock;
        this.bulletins = bulletins;
        this.announcements = announcements;
        this.entertainment = entertainment;
    }

    /**
     * 返回已启用城市以及全站此刻生效的通知。
     * @throws ResourceNotFoundException 城市不存在、已停用
     */
    public List<NoticeView> notices(CityCode city) {
        regions.requireEnabledCity(city);
        return bulletins.active(city, clock.instant());
    }

    /**
     * 返回可见的官方问答，空白查询词匹配全部公开条目。
     * @throws ResourceNotFoundException 城市不存在、已停用
     */
    public List<FaqView> faqs(CityCode city, @Nullable String keyword) {
        regions.requireEnabledCity(city);
        return bulletins.faqs(city, keyword == null ? "" : keyword.strip());
    }

    /**
     * 返回当前可见公告页，依据共享时钟计算新近标记。
     * @throws ResourceNotFoundException 城市不存在、已停用
     */
    public PageResult<AnnouncementCard> announcements(CityCode city, PageQuery page) {
        regions.requireEnabledCity(city);
        return announcements.feed(city, clock.instant(), page);
    }

    /**
     * 在全站和本城公开范围内按标识读取公告。
     * @throws ResourceNotFoundException 城市不存在、已停用或指定内容对当前城市不可见
     */
    public AnnouncementDetail announcement(CityCode city, UUID id) {
        regions.requireEnabledCity(city);
        return announcements.detail(city, clock.instant(), id);
    }

    /**
     * 返回指定分类的精选和普通分页；分类为空表示全部栏目。
     * @throws ResourceNotFoundException 城市不存在、已停用
     */
    public EntertainmentChannel entertainments(CityCode city, @Nullable EntertainmentCategory category, PageQuery page) {
        regions.requireEnabledCity(city);
        return entertainment.channel(city, clock.instant(), category, page);
    }

    /**
     * 展开本城已发布文章的公开媒体和导航。
     * @throws ResourceNotFoundException 城市不存在、已停用或指定内容对当前城市不可见
     */
    public EntertainmentDetail entertainment(CityCode city, UUID id) {
        regions.requireEnabledCity(city);
        return entertainment.detail(city, clock.instant(), id);
    }
}
