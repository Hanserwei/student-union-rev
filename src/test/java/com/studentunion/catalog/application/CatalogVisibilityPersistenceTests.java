package com.studentunion.catalog.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.PublishedListingCardSummary;
import com.studentunion.catalog.application.browse.ListingCardResponse;
import com.studentunion.catalog.application.collection.CollectionDetail;
import com.studentunion.catalog.application.detail.LegacyListingResponse;
import com.studentunion.catalog.application.detail.ListingDetailResponse;
import com.studentunion.catalog.application.detail.ListingMediaResponse;
import com.studentunion.catalog.application.detail.MemberMediaDescriptor;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.ResourceNotFoundException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 先注册容器扩展，让 Spring 在数据库仍在线时完成 Modulith 的关闭查询。
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles({"dev", "test"})
@Sql("/catalog/discovery.sql")
@Transactional
@DisplayName("PostgreSQL 档案、媒体与专区的可见边界")
class CatalogVisibilityPersistenceTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final CityCode CD = new CityCode("cd");
    private static final CityCode CQ = new CityCode("cq");

    @Autowired CatalogQueries queries;
    @Autowired PublicListingLookup lookup;
    @Autowired JdbcClient jdbc;

    @Nested
    @DisplayName("供收藏与报告使用的批量投影")
    class PublishedCards {

        @Test
        @DisplayName("批量返回开放城市的已核验档案，跳过隐藏档案及重复标识")
        void projectsOnlyPublicCards() {
            List<UUID> ids = jdbc.sql("SELECT id FROM listing").query(UUID.class).list();
            UUID visible = lookup.requirePublished(CD, "A1").listingId();
            jdbc.sql("UPDATE city SET enabled = false WHERE code = 'cq'").update();
            jdbc.sql("UPDATE district SET enabled = false WHERE code = 'jj'").update();

            Map<UUID, PublishedListingCardSummary> result = lookup.findPublishedCardsByIds(ids);

            assertThat(result).hasSize(5);
            assertThat(result.get(visible)).satisfies(card -> {
                assertThat(card.districtName()).isEqualTo("锦江区");
                assertThat(card.coverThumbnailUrl()).isEqualTo("https://media.example.org/public");
                assertThat(card.minPriceAmount()).isEqualTo(120);
                assertThat(card.tags()).isNotEmpty();
            });
            assertThat(lookup.findPublishedCardsByIds(List.of(visible, visible))).containsOnlyKeys(visible);
        }

        @Test
        @DisplayName("停用城市后按稳定标识也无法访问此前公开的档案")
        void disabledCityHidesReference() {
            UUID id = lookup.requirePublished(CQ, "A1").listingId();
            assertThat(lookup.findPublishedById(id)).contains(lookup.requirePublished(CQ, "A1"));

            jdbc.sql("UPDATE city SET enabled = false WHERE code = 'cq'").update();

            assertThat(lookup.findPublishedById(id)).isEmpty();
        }
    }

    @Nested
    @DisplayName("草稿、已下架和已撤销档案")
    class HiddenListings {

        @ParameterizedTest
        @ValueSource(strings = {"H-P", "H-U", "H-R"})
        @DisplayName("当前编号无法读取公开详情")
        void hiddenDetail(String code) {
            assertThatThrownBy(() -> queries.detail(CD, code)).isInstanceOf(ResourceNotFoundException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"old-H-P", "old-H-U", "old-H-R", "H-P", "H-U", "H-R"})
        @DisplayName("别名和旧路径的当前编号也受可见条件约束")
        void hiddenLegacy(String code) {
            assertThatThrownBy(() -> queries.legacy(CD, CD, code)).isInstanceOf(ResourceNotFoundException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"H-P", "H-U", "H-R"})
        @DisplayName("具有会员媒体的隐藏档案也不能读取实拍")
        void hiddenMemberGallery(String code) {
            assertThatThrownBy(() -> queries.realShots(CD, code)).isInstanceOf(ResourceNotFoundException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"H-P", "H-U", "H-R"})
        @DisplayName("跨模块查找端口使用同一发布与核验门槛")
        void hiddenPort(String code) {
            assertThatThrownBy(() -> lookup.requirePublished(CD, code)).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("按访问级别读取媒体")
    class Media {

        @Test
        @DisplayName("公开详情只载入公开轮播，并单独统计会员图数量")
        void detailContainsOnlyPublicMedia() {
            ListingDetailResponse detail = queries.detail(CD, "A1");

            assertThat(detail.media()).extracting(ListingMediaResponse::url)
                    .containsExactly("https://media.example.org/public");
            assertThat(detail.realShotCount()).isOne();
        }

        @Test
        @DisplayName("无缩略图的视频不得替代图片封面")
        void skipVideoAsImage() {
            UUID id = lookup.requirePublished(CD, "A1").listingId();
            jdbc.sql("UPDATE listing_media SET sort_order=1 WHERE listing_id=?").param(id).update();
            jdbc.sql("""
                    INSERT INTO listing_media(listing_id,access_level,media_type,url,sort_order)
                    VALUES(?,'PUBLIC','VIDEO','https://media.example.org/movie.mp4',0)
                    """).param(id).update();

            assertThat(lookup.findPublishedCardsByIds(List.of(id)).get(id).coverThumbnailUrl())
                    .isEqualTo("https://media.example.org/public");
        }

        @Test
        @DisplayName("会员文件查询在同一合法地址因下架再次访问时拒绝交付")
        void recheckAfterWithdrawal() {
            MemberMediaDescriptor item = queries.realShots(CD, "A1").getFirst();
            assertThat(queries.requireMemberMedia(CD, "A1", item.id())).isEqualTo(item);

            jdbc.sql("UPDATE listing SET publish_status='UNPUBLISHED' WHERE city_code='cd' AND display_code='A1'")
                    .update();

            assertThatThrownBy(() -> queries.requireMemberMedia(CD, "A1", item.id()))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("会员实拍列表单独筛选会员媒体")
        void memberGallery() {
            List<MemberMediaDescriptor> gallery = queries.realShots(CD, "A1");

            assertThat(gallery).singleElement().satisfies(item -> {
                assertThat(item.mediaType()).isEqualTo("IMAGE");
                assertThat(item.hasThumbnail()).isTrue();
            });
        }

        @Test
        @DisplayName("可见档案缺少会员媒体时返回空列表")
        void emptyMemberGallery() {
            assertThat(queries.realShots(CD, "A10")).isEmpty();
        }
    }

    @Nested
    @DisplayName("旧路径与城市隔离")
    class Legacy {

        @Test
        @DisplayName("跨城打开旧链接按目标城市解析历史编号")
        void resolvesTargetAlias() {
            LegacyListingResponse result = queries.legacy(CQ, CD, "old-A1");

            assertThat(result.cityCode()).isEqualTo("cd");
            assertThat(result.canonicalDisplayCode()).isEqualTo("A1");
            assertThat(result.detail().stageName()).isEqualTo("青竹");
        }

        @Test
        @DisplayName("当前展示编号优先于另一份历史档案的同名别名")
        void canonicalCodeTakesPrecedence() {
            jdbc.sql("""
                    INSERT INTO listing_code_alias(city_code, alias_code, listing_id)
                    SELECT city_code, 'A1', id FROM listing WHERE city_code = 'cd' AND display_code = 'A10'
                    """).update();

            assertThat(queries.legacy(CD, CD, "A1").canonicalDisplayCode()).isEqualTo("A1");
        }

        @Test
        @DisplayName("跨模块端口按城市区分相同编号")
        void lookupUsesTargetCity() {
            assertThat(lookup.requirePublished(CQ, "A1").stageName()).isEqualTo("异城同号");
        }

        @Test
        @DisplayName("停用的目标城市不可用于旧链接")
        void rejectsDisabledCity() {
            assertThatThrownBy(() -> queries.legacy(CD, new CityCode("off"), "A1"))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("专区规则与人工选入")
    class Collections {

        @Test
        @DisplayName("入口计数合并可见档案，规则及人工重复命中只计一次")
        void countsOnlyVisibleUniqueListings() {
            assertThat(queries.collections(CD)).singleElement().satisfies(card -> {
                assertThat(card.slug()).isEqualTo("mixed");
                assertThat(card.matchingCount()).isEqualTo(5);
            });
        }

        @Test
        @DisplayName("混合专区载入所有唯一成员，过滤两种来源中的隐藏档案")
        void combinesVisibleListings() {
            CollectionDetail result = queries.collection(CD, "mixed", PageQuery.of(0));

            assertThat(result.listings().totalElements()).isEqualTo(5);
            assertThat(result.listings().items()).extracting(ListingCardResponse::displayCode)
                    .containsExactlyInAnyOrder("A1", "A10", "C3", "D4", "E5");
        }

        @Test
        @DisplayName("没有专区的城市返回空入口列表")
        void emptyCollectionCity() {
            assertThat(queries.collections(CQ)).isEmpty();
        }

        @Test
        @DisplayName("按其他城市的 slug 不可读取专区详情")
        void cannotReadForeignCollection() {
            assertThatThrownBy(() -> queries.collection(CQ, "mixed", PageQuery.of(0)))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }
}
