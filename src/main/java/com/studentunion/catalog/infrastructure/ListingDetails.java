package com.studentunion.catalog.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.PublishedListingRef;
import com.studentunion.catalog.application.browse.TagSummary;
import com.studentunion.catalog.application.detail.ContactResponse;
import com.studentunion.catalog.application.detail.ListingDetailResponse;
import com.studentunion.catalog.application.detail.ListingMediaResponse;
import com.studentunion.catalog.application.detail.MemberMediaDescriptor;
import com.studentunion.catalog.application.detail.OfferResponse;
import com.studentunion.region.DistrictSummary;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 公开详情及会员实拍读取器，用明确的列与访问级别划定两个投影的边界。 */
@Repository
public class ListingDetails {

    private static final String CHILD_SCOPE = " WHERE listing_id IN (SELECT l.id " + VisibleListings.FROM
            + " AND l.id = :id) ";
    private static final String CHILD_ORDER = " ORDER BY sort_order, id";
    private static final String PROFILE = """
            SELECT l.id, l.display_code, l.stage_name, l.district_id, l.landmark, l.availability_status,
                   l.verified_badge, l.profile_summary, l.age, l.service_description, l.min_price_amount, l.published_at,
                   l.height_cm, l.weight_description, l.cup_description, l.public_verified_on,
                   (SELECT count(*) FROM listing_media m WHERE m.listing_id = l.id
                    AND m.access_level = 'MEMBER_ONLY') AS real_shot_count
            """;
    private static final String MEMBER_COLUMNS = """
            SELECT id, media_type, private_thumbnail AS has_thumbnail, sort_order
            FROM listing_media
            """;

    private final JdbcClient jdbc;
    private final CatalogTags tags;

    ListingDetails(JdbcClient jdbc, CatalogTags tags) {
        this.jdbc = jdbc;
        this.tags = tags;
    }

    /** 档案引用仅接受当前编号，不包含账户、核验信息和媒体。 */
    public PublishedListingRef reference(CityCode city, String code) {
        return jdbc.sql("SELECT l.id, l.display_code, l.stage_name, l.availability_status " + VisibleListings.FROM
                + " AND l.display_code = :code")
                .param("city", city.value()).param("code", code).query((rs, row) -> new PublishedListingRef(
                        rs.getObject("id", UUID.class), city, rs.getString("display_code"), rs.getString("stage_name"),
                        AvailabilityStatus.valueOf(rs.getString("availability_status"))))
                .optional().orElseThrow(ListingDetails::missing);
    }

    /** 当前编号优先于同城别名，已经占用的隐藏编号不回退到其他档案。 */
    public String resolveLegacy(String city, String code) {
        return jdbc.sql("SELECT l.display_code " + VisibleListings.FROM + """
                 AND (l.display_code = :code OR (
                    EXISTS (SELECT 1 FROM listing_code_alias a WHERE a.city_code = l.city_code
                               AND a.listing_id = l.id AND a.alias_code = :code)
                    AND NOT EXISTS (SELECT 1 FROM listing owner WHERE owner.city_code = :city
                                    AND owner.display_code = :code)))
                ORDER BY (l.display_code = :code) DESC LIMIT 1
                """).param("city", city).param("code", code).query(String.class).optional()
                .orElseThrow(ListingDetails::missing);
    }

    /** 公开详情只读公开媒体 URL，会员实拍数量在档案主查询中单独计算。 */
    public ListingDetailResponse detail(VisibleListings scope, String code) {
        Profile profile = jdbc.sql(PROFILE + VisibleListings.FROM + " AND l.display_code = :code")
                .param("city", scope.city()).param("code", code)
                .query((rs, row) -> Profile.read(rs, scope)).optional().orElseThrow(ListingDetails::missing);
        UUID id = profile.id();
        String city = scope.city();
        return profile.assemble(tags.forListings(city, List.of(id)).getOrDefault(id, List.of()),
                offers(city, id), contacts(city, id), media(city, id, AccessLevel.PUBLIC));
    }

    /** 认证后使用规范编号重新确认档案可见性，空媒体列表表示尚无实拍。 */
    public List<MemberMediaDescriptor> realShots(CityCode city, String code) {
        UUID id = reference(city, code).listingId();
        return jdbc.sql(MEMBER_COLUMNS + CHILD_SCOPE + " AND access_level = 'MEMBER_ONLY'" + CHILD_ORDER)
                .param("city", city.value()).param("id", id).query(MemberMediaDescriptor.class).list();
    }

    /** 单个文件读取再次确认档案及原图授权，防止图库请求后内容下架仍能使用旧地址。 */
    public MemberMediaDescriptor requireRealShot(CityCode city, String code, UUID mediaId) {
        return jdbc.sql(MEMBER_COLUMNS + " WHERE id = :media AND access_level = 'MEMBER_ONLY' AND listing_id IN ("
                + "SELECT l.id " + VisibleListings.FROM + " AND l.display_code = :code)")
                .param("city", city.value()).param("code", code).param("media", mediaId)
                .query(MemberMediaDescriptor.class).optional().orElseThrow(ListingDetails::missing);
    }

    private List<OfferResponse> offers(String city, UUID id) {
        return jdbc.sql("""
                SELECT label, price_amount, currency, service_count, duration_minutes, sort_order FROM listing_offer
                """ + CHILD_SCOPE + CHILD_ORDER).param("city", city).param("id", id)
                .query(OfferResponse.class).list();
    }

    private List<ContactResponse> contacts(String city, UUID id) {
        return jdbc.sql("""
                SELECT channel, display_label, CASE WHEN available THEN external_url END AS external_url,
                       available, sort_order FROM listing_contact
                """ + CHILD_SCOPE + CHILD_ORDER).param("city", city).param("id", id)
                .query(ContactResponse.class).list();
    }

    private List<ListingMediaResponse> media(String city, UUID id, AccessLevel level) {
        return jdbc.sql("SELECT id, media_type, url, thumbnail_url, sort_order FROM listing_media "
                + CHILD_SCOPE + " AND access_level = :level" + CHILD_ORDER)
                .param("city", city).param("id", id).param("level", level.name())
                .query(ListingMediaResponse.class).list();
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("当前城市中无此公开档案");
    }

    /**
     * 主行在单次查询中固化，随后在同一只读事务内加载已授权的子表。
     *
     * @param id 档案的稳定标识，展示编号变更后仍指向同一档案
     * @param code 档案在所属城市当前使用的展示编号，用于生成详情路径
     * @param name 档案对外展示的花名
     * @param district 档案所属行政区的公开摘要，保留既有地址可解释性
     * @param landmark 供访客辨认位置的公开地标文案
     * @param status 档案的营业状态，与发布和合规核验分别维护
     * @param badge 当前公开资料是否展示认证徽标，人工合规核验另行记录
     * @param summary 用于档案公开介绍的摘要文案
     * @param age 获准展示的周岁年龄，未提供时为空
     * @param services 随档案一同送审的服务说明，供详情页展示
     * @param price 人民币档位的最低报价（整元），没有人民币档位时为空
     * @param publishedAt 档案最近一次进入公开状态的 UTC 时刻
     * @param realShotCount 该档案受保护的会员实拍数量，公开详情仅返回计数
     * @param heightCm 获准展示的身高（厘米），必须为正整数，未提供时为空
     * @param weightDescription 获准展示的体重描述，最多 80 个 Unicode 码点，未提供时为空
     * @param cupDescription 获准展示的罩杯描述，最多 40 个 Unicode 码点，未提供时为空
     * @param publicVerifiedOn 获准公开的认证日历日期，不含时刻或时区，未提供时为空
     */
    private record Profile(
            UUID id,
            String code,
            String name,
            DistrictSummary district,
            String landmark,
            AvailabilityStatus status,
            boolean badge,
            String summary,
            @Nullable Integer age,
            String services,
            @Nullable Integer price,
            Instant publishedAt,
            long realShotCount,
            @Nullable Integer heightCm,
            @Nullable String weightDescription,
            @Nullable String cupDescription,
            @Nullable LocalDate publicVerifiedOn) {

        static Profile read(ResultSet rs, VisibleListings scope) throws SQLException {
            return new Profile(
                    rs.getObject("id", UUID.class),
                    rs.getString("display_code"),
                    rs.getString("stage_name"),

                    scope.district(rs.getObject("district_id", UUID.class)),
                    rs.getString("landmark"),
                    AvailabilityStatus.valueOf(rs.getString("availability_status")),
                    rs.getBoolean("verified_badge"),

                    rs.getString("profile_summary"),
                    rs.getObject("age", Integer.class),
                    rs.getString("service_description"),

                    rs.getObject("min_price_amount", Integer.class),
                    rs.getTimestamp("published_at").toInstant(),
                    rs.getLong("real_shot_count"),

                    rs.getObject("height_cm", Integer.class),
                    rs.getString("weight_description"),
                    rs.getString("cup_description"),
                    rs.getObject("public_verified_on", LocalDate.class));
        }

        ListingDetailResponse assemble(List<TagSummary> tags, List<OfferResponse> offers,
                List<ContactResponse> contacts,
                List<ListingMediaResponse> media) {
            return new ListingDetailResponse(
                    id,
                    code,
                    name,
                    district,
                    landmark,

                    status,
                    badge,
                    summary,
                    age,
                    services,

                    price,
                    publishedAt,

                    List.copyOf(tags),
                    offers,
                    contacts,
                    media,
                    realShotCount,

                    heightCm,
                    weightDescription,
                    cupDescription,
                    publicVerifiedOn);
        }
    }
}
