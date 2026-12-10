package com.studentunion.identity.application.favorite;

import java.sql.Timestamp;
import java.time.Clock;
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
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 个人收藏仅以当前账号为归属。跨模块可见性由车库一次批量裁决。 */
@Service
public class FavoriteService {
    /** 首页星标每批最多处理的档案标识数，包括重复项。 */
    public static final int MAX_STATUS_IDS = 100;

    private static final String VISIBLE_FAVORITES = " FROM user_favorite f JOIN "
            + PublicListingLookup.VISIBLE_IDENTITIES_VIEW
            + " v ON v.id = f.listing_id AND v.city_code = f.city_code WHERE f.user_id = :owner";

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
                    INSERT INTO user_favorite(user_id, listing_id, city_code, created_at)
                    VALUES(?, ?, ?, ?) ON CONFLICT DO NOTHING
                    """).params(owner, ref.listingId(), city.value(), Timestamp.from(clock.instant())).update();
        } else {
            jdbc.sql("DELETE FROM user_favorite WHERE user_id = ? AND listing_id = ? AND city_code = ?")
                    .params(owner, ref.listingId(), city.value()).update();
        }
    }

    /** 个人中心只需要可见收藏总数，读取计数不会物化全部档案。 */
    public long count(UUID owner) {
        return visibleFavorites(owner).count();
    }

    /** 在同一快照内先对可见收藏分页，再批量补全当前页卡片。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<PublishedListingCardSummary> list(UUID owner, PageQuery page) {
        JdbcListQuery query = visibleFavorites(owner);
        long total = query.count();
        if (page.offset() >= total) {
            return new PageResult<>(List.of(), page, total);
        }
        List<UUID> ids = query.page("f.listing_id", page).query(UUID.class).list();
        Map<UUID, PublishedListingCardSummary> cards = listings.findPublishedCardsByIds(ids);
        return new PageResult<>(ids.stream().map(cards::get).toList(), page, total);
    }

    /** 限制请求基数，身份始终来自服务端会话。 */
    public Set<UUID> status(UUID owner, Collection<UUID> listingIds) {
        if (listingIds.size() > MAX_STATUS_IDS) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "每次最多查询 100 个档案");
        }
        if (listingIds.isEmpty()) {
            return Set.of();
        }
        return Set
                .copyOf(jdbc.sql("SELECT listing_id FROM user_favorite WHERE user_id = :owner AND listing_id IN (:ids)")
                        .param("owner", owner).param("ids", listingIds).query(UUID.class).list());
    }

    private JdbcListQuery visibleFavorites(UUID owner) {
        return new JdbcListQuery(VISIBLE_FAVORITES, "f.created_at DESC, f.listing_id DESC",
                sql -> jdbc.sql(sql).param("owner", owner));
    }
}
