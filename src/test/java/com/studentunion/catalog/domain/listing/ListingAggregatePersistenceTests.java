package com.studentunion.catalog.domain.listing;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.collection.ListingCollection;
import com.studentunion.catalog.domain.collection.ListingCollectionRepository;
import com.studentunion.catalog.domain.collection.RuleMode;
import com.studentunion.catalog.domain.profile.ContactChannel;
import com.studentunion.catalog.domain.profile.ListingContact;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingOffer;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.catalog.domain.tag.Tag;
import com.studentunion.catalog.domain.tag.TagGroup;
import com.studentunion.catalog.domain.tag.TagGroupRepository;
import com.studentunion.catalog.domain.tag.TagRepository;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 先注册容器扩展，让 Spring 在数据库仍在线时完成 Modulith 的关闭查询。
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles({"dev", "test"})
@Transactional
@DisplayName("档案聚合的 PostgreSQL 写仓储与约束")
class ListingAggregatePersistenceTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final CityCode CITY = new CityCode("cd");
    private static final DistrictId DISTRICT = new DistrictId(UUID.randomUUID());

    @Autowired
    JdbcClient jdbc;
    @Autowired
    ListingRepository listings;
    @Autowired
    TagGroupRepository groups;
    @Autowired
    TagRepository tags;
    @Autowired
    ListingCollectionRepository collections;

    @BeforeEach
    void createRegion() {
        jdbc.sql("INSERT INTO city(code, name, site_domain) VALUES ('cd', '成都站', 'cd.example.org')").update();
        jdbc.sql("INSERT INTO district(id, city_code, code, name) VALUES (?, 'cd', 'jj', '锦江区')")
                .param(DISTRICT.value()).update();
    }

    @Test
    @DisplayName("档案入队回滚时业务行、Modulith 发布及通知任务均不保留")
    void rollsBackPendingNotification() {
        Listing listing = draft();
        listing.recordReviewTransition(null, Instant.now());
        UUID id = listings.save(listing).id();
        UUID event = jdbc.sql("""
                SELECT (serialized_event::jsonb ->> 'eventId')::uuid FROM event_publication
                WHERE listener_id = 'telegrambot.listing-pending-review' AND serialized_event::jsonb ->> 'listingId' = ?
                """).param(id.toString()).query(UUID.class).single();

        TestTransaction.flagForRollback();
        TestTransaction.end();

        assertThat(jdbc.sql("SELECT id FROM listing WHERE id = ?").param(id).query(UUID.class).list()).isEmpty();
        assertThat(jdbc.sql("SELECT id FROM event_publication WHERE serialized_event::jsonb ->> 'eventId' = ?")
                .param(event.toString()).query(UUID.class).list()).isEmpty();
        assertThat(jdbc.sql("SELECT id FROM telegram_bot_delivery WHERE event_id = ?")
                .param(event).query(UUID.class).list()).isEmpty();
    }

    @Test
    @DisplayName("保存并重载全量子项，改号后生成别名并撤下原版资料")
    void roundTripsReviewedAggregate() {
        Listing listing = draft();
        UUID tag = saveTag();
        listing.replaceTags(Set.of(tag));
        listing.replaceContacts(Set.of(new ListingContact(UUID.randomUUID(), ContactChannel.TELEGRAM,
                "公开入口", "https://example.org/support", true, 0)));
        listing.replaceMedia(Set.of(new ListingMedia(UUID.randomUUID(), AccessLevel.MEMBER_ONLY, MediaType.IMAGE,
                null, null, 1, false)));
        listing.replaceOffers(Set.of(new ListingOffer(UUID.randomUUID(), "标准档", 60, "CNY", 1, null, 0)));
        Instant at = Instant.parse("2026-01-01T00:00:00Z");
        listing.verifyCompliance(new CurrentUser("reviewer", Set.of(ActorRole.REVIEWER)),
                new ReviewFindings(true, true), at);
        listing.publish(at);
        listings.save(listing);

        Listing loaded = listings.findById(listing.id()).orElseThrow();
        assertThat(loaded.publishStatus()).isEqualTo(PublishStatus.PUBLISHED);
        assertThat(loaded.minPriceAmount()).isEqualTo(60);
        loaded.rename("new-code");
        listings.save(loaded);

        assertThat(jdbc.sql("SELECT alias_code FROM listing_code_alias").query(String.class).single())
                .isEqualTo("original");
        assertThat(jdbc.sql("SELECT compliance_status FROM listing").query(String.class).single()).isEqualTo("PENDING");
        assertThat(jdbc.sql("SELECT tag_id FROM listing_tag").query(UUID.class).single()).isEqualTo(tag);
        assertThat(jdbc.sql("SELECT available FROM listing_contact").query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("SELECT access_level FROM listing_media").query(String.class).single())
                .isEqualTo("MEMBER_ONLY");
    }

    @Test
    @DisplayName("专区保存同城手工选入与标签规则，清空规则时一并移除旧关系")
    void replacesCollectionRules() {
        UUID tag = saveTag();
        UUID listing = listings.save(draft()).id();
        UUID collectionId = UUID.randomUUID();
        var collection = new ListingCollection(collectionId, CITY, "selected", "本市专题", "精选",
                null, RuleMode.HYBRID, 1);
        collection.replaceRules(RuleMode.HYBRID, Set.of(tag), Map.of(listing, 2));
        collections.save(collection);

        assertThat(jdbc.sql("SELECT listing_id FROM collection_listing").query(UUID.class).single()).isEqualTo(listing);
        assertThat(jdbc.sql("SELECT tag_id FROM collection_tag").query(UUID.class).single()).isEqualTo(tag);
        ListingCollection saved = collections.findById(collectionId).orElseThrow();
        saved.replaceRules(RuleMode.MANUAL, Set.of(), Map.of());
        collections.save(saved);

        assertThat(jdbc.sql("SELECT count(*) FROM collection_listing").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM collection_tag").query(Long.class).single()).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 17})
    @DisplayName("选填年龄可按非负整数原样保存和读取")
    void roundTripsAge(int age) {
        var profile = new ListingProfile("导览示例", "中心", "公开介绍", age, "导览说明", false,
                null, null, null, null);
        Listing draft = Listing.draft(CITY, "guide", DISTRICT, profile);

        listings.save(draft);

        assertThat(listings.findById(draft.id()).orElseThrow().profile().age()).isEqualTo(age);
    }

    @Test
    @DisplayName("数据库仍拒绝缺少核验记录的合规状态")
    void requiresVerificationMetadata() {
        UUID id = listings.save(draft()).id();

        assertThatThrownBy(() -> jdbc.sql("""
                UPDATE listing SET compliance_status = 'VERIFIED' WHERE id = ?
                """).param(id).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("数据库拒绝负数年龄")
    void rejectsNegativeAge() {
        UUID id = listings.save(draft()).id();

        assertThatThrownBy(() -> jdbc.sql("UPDATE listing SET age = -1 WHERE id = ?").param(id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("数据库禁止将本站公开对象写入会员实拍行")
    void refusesManagedPublicUrlForMemberMedia() {
        UUID listing = listings.save(draft()).id();
        String url = "/api/v1/public/media/listing-public/2026/12/87bec9ad-102a-4f63-8289-da549e5c16af.png";

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO listing_media(listing_id, access_level, media_type, url)
                VALUES (?, 'MEMBER_ONLY', 'IMAGE', ?)
                """).params(listing, url).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("数据库拒绝把审核凭证写入档案媒体表")
    void databaseRejectsPrivateEvidence() {
        UUID listing = listings.save(draft()).id();

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO listing_media(listing_id, access_level, media_type, url)
                VALUES (?, 'PRIVATE_REVIEW_EVIDENCE', 'IMAGE', 'https://example.org/private')
                """).param(listing).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("数据库拒绝缺少核验记录的公开状态")
    void databaseRequiresVerification() {
        UUID listing = listings.save(draft()).id();

        assertThatThrownBy(() -> jdbc.sql("""
                UPDATE listing SET publish_status = 'PUBLISHED', published_at = now() WHERE id = ?
                """).param(listing).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("外币报价按原币种往返写库，缺少人民币档位时排序价格维持为空")
    void preservesOriginalCurrency() {
        Listing listing = draft();
        listing.replaceOffers(Set.of(new ListingOffer(UUID.randomUUID(), "原币报价", 40, "EUR", 1, null, 0)));

        listings.save(listing);

        assertThat(jdbc.sql("SELECT currency FROM listing_offer WHERE listing_id = ?").param(listing.id())
                .query(String.class).single()).isEqualTo("EUR");
        assertThat(listings.findById(listing.id()).orElseThrow().minPriceAmount()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {".", "..", "a/b", "a;b", "a b", "a%b", "a#b", "a\\b", "a\nb", "a?b"})
    @DisplayName("PostgreSQL 单段校验也拒绝歧义路径")
    void rejectsUnroutableSegmentsInDatabase(String segment) {
        assertThat(jdbc.sql("SELECT catalog_valid_path_segment(?)").param(segment).query(Boolean.class).single())
                .isFalse();
    }

    @Test
    @DisplayName("数据库当前编号不能占用固定读取端点")
    void rejectsReservedCanonicalCode() {
        UUID listingId = listings.save(draft()).id();

        assertThatThrownBy(() -> jdbc.sql("UPDATE listing SET display_code = 'filters' WHERE id = ?")
                .param(listingId).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"成都-壹号_A1.02~", "A+B", "A@B", "中文e\u0301"})
    @DisplayName("含中文、组合字符和路径内合法标点的当前号与旧号均可保存")
    void savesDistinctCanonicalAndLegacyPaths(String displayCode) {
        Listing listing = draft();
        listing.rename(displayCode);
        listing.rememberLegacyCode("旧" + displayCode);
        listing.rememberLegacyCode("filters");
        listings.save(listing);
        collections.save(new ListingCollection(UUID.randomUUID(), CITY, "filters", "专题", "", null,
                RuleMode.MANUAL, 0));

        assertThat(jdbc.sql("SELECT display_code FROM listing").query(String.class).single())
                .isEqualTo(displayCode);
        assertThat(jdbc.sql("SELECT alias_code FROM listing_code_alias").query(String.class).list())
                .contains("filters", "旧" + displayCode);
        assertThat(jdbc.sql("SELECT slug FROM collection").query(String.class).single()).isEqualTo("filters");
    }

    private UUID saveTag() {
        UUID groupId = UUID.randomUUID();
        groups.save(new TagGroup(groupId, "other", "其他", true, 0, true));
        UUID tagId = UUID.randomUUID();
        tags.save(new Tag(tagId, AggregateReference.to(groupId), "quick", "快捷", "释义", null, true, 0, true));
        return tagId;
    }

    private static Listing draft() {
        return Listing.draft(CITY, "original", DISTRICT,
                new ListingProfile("导览示例", "中心", "获准公开的资料", 24, "服务说明", false, null, null, null, null));
    }
}
