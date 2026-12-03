package com.studentunion.identity.application.favorite;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.PublishedListingCardSummary;
import com.studentunion.catalog.PublishedListingRef;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/** 个人收藏仅以当前账号为归属。跨模块可见性由车库一次批量裁决。 */
@Service
public class FavoriteService {
    /** 首页星标每批最多处理的档案标识数，包括重复项。 */
    public static final int MAX_STATUS_IDS = 100;

    private final JdbcClient jdbc;
    private final PublicListingLookup listings;
    private final Clock clock;

    FavoriteService(JdbcClient jdbc, PublicListingLookup listings, Clock clock) {
        this.jdbc = jdbc;
        this.listings = listings;
        this.clock = clock;
    }

    /** 校验当前城市已发布档案后幂等新增或删除收藏。 */
    @Transactional
    public void change(UUID owner, CityCode city, String displayCode, boolean add) {
        PublishedListingRef ref = listings.requirePublished(city, displayCode);
        if (add) {
            jdbc.sql("""
                    INSERT INTO user_favorite(user_id,listing_id,city_code,created_at)
                    VALUES(?,?,?,?) ON CONFLICT DO NOTHING
                    """).params(owner, ref.listingId(), city.value(), Timestamp.from(clock.instant())).update();
        } else {
            jdbc.sql("DELETE FROM user_favorite WHERE user_id=? AND listing_id=? AND city_code=?")
                    .params(owner, ref.listingId(), city.value()).update();
        }
    }

    /** 批量补全收藏，过滤失效档案后再计算偏移及总数，保证被下架记录不会挤占当前页。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<PublishedListingCardSummary> list(UUID owner, PageQuery page) {
        List<UUID> ids = jdbc.sql("""
                SELECT listing_id FROM user_favorite WHERE user_id=? ORDER BY created_at DESC,listing_id DESC
                """).param(owner).query(UUID.class).list();
        List<PublishedListingCardSummary> items = new ArrayList<>(page.size());
        long visible = 0;
        // 分块控制 IN 参数与卡片驻留内存；先按收藏顺序过滤再分页，计数遍历同一数据库快照。
        for (int start = 0; start < ids.size(); start += 1000) {
            List<UUID> batch = ids.subList(start, Math.min(start + 1000, ids.size()));
            Map<UUID, PublishedListingCardSummary> cards = listings.findPublishedCardsByIds(batch);
            for (UUID id : batch) {
                PublishedListingCardSummary card = cards.get(id);
                if (card == null) {
                    continue;
                }
                if (visible >= page.offset() && items.size() < page.size()) {
                    items.add(card);
                }
                visible++;
            }
        }
        return new PageResult<>(items, page, visible);
    }

    /** 限制请求基数，身份始终来自服务端会话。 */
    public Set<UUID> status(UUID owner, Collection<UUID> listingIds) {
        if (listingIds.size() > MAX_STATUS_IDS) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "每次最多查询 100 个档案");
        }
        if (listingIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jdbc.sql("SELECT listing_id FROM user_favorite WHERE user_id=:owner AND listing_id IN (:ids)")
                .param("owner", owner).param("ids", listingIds).query(UUID.class).list());
    }
}
