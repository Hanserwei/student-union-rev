package com.studentunion.catalog.application;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.application.browse.ListingCardResponse;
import com.studentunion.catalog.application.browse.ListingFilter;
import com.studentunion.catalog.application.browse.ListingSearchResponse;
import com.studentunion.catalog.application.browse.ListingSort;
import com.studentunion.catalog.application.browse.ListingSuggestion;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;

import static com.studentunion.catalog.application.browse.ListingSort.PRICE_ASC;
import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 先注册容器扩展，让 Spring 在数据库仍在线时完成 Modulith 的关闭查询。
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@Sql("/catalog/discovery.sql")
@DisplayName("车库筛选、稳定分页与搜索一致性")
class CatalogDiscoveryPersistenceTests {

    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final CityCode CD = new CityCode("cd");
    private static final PageQuery PAGE = PageQuery.of(0);
    private static final UUID JINJIANG = UUID.fromString("10000000-0000-0000-0000-000000000001");

    @Autowired CatalogQueries catalog;
    @Autowired JdbcClient jdbc;

    @Test
    @DisplayName("同组任一标签、跨组全部满足，再叠加行政区、业务状态和快捷标签")
    void intersectsFilters() {
        Set<UUID> selected = Set.copyOf(jdbc.sql("SELECT id FROM tag WHERE code IN ('a','b','c')")
                .query(UUID.class).list());
        ListingFilter filter = new ListingFilter(JINJIANG, selected, "quick", AvailabilityStatus.OPEN, PRICE_ASC);

        PageResult<ListingCardResponse> hits = catalog.listings(CD, filter, PAGE);

        assertThat(hits.totalElements()).isEqualTo(2);
        assertThat(hits.items()).extracting(ListingCardResponse::displayCode).containsExactly("A10", "A1");
    }

    @Test
    @DisplayName("缺少另一分组标签的档案即使同区且命中快捷标签也不返回")
    void rejectsPartialGroupMatch() {
        Set<UUID> selected = Set.copyOf(jdbc.sql("SELECT id FROM tag WHERE code IN ('a','b','c')")
                .query(UUID.class).list());
        ListingFilter filter = new ListingFilter(JINJIANG, selected, "quick", null, PRICE_ASC);

        assertThat(catalog.listings(CD, filter, PAGE).items()).extracting(ListingCardResponse::displayCode)
                .containsExactly("A10", "A1");
    }

    @Test
    @DisplayName("跨城筛选条件返回业务参数错误")
    void refusesForeignDistrict() {
        UUID jiangbei = UUID.fromString("10000000-0000-0000-0000-000000000003");
        ListingFilter filter = new ListingFilter(jiangbei, Set.of(), null, null, PRICE_ASC);

        assertThatThrownBy(() -> catalog.listings(CD, filter, PAGE)).isInstanceOf(BusinessException.class);
    }

    @ParameterizedTest
    @CsvSource({"PRICE_ASC,E5 A10 A1 D4 C3", "PRICE_DESC,D4 A10 A1 E5 C3",
            "TIME_ASC,E5 D4 C3 A10 A1", "TIME_DESC,E5 D4 C3 A10 A1"})
    @DisplayName("同值按 ID 倒序跨页，价格两种排序均把未报价放在末尾")
    void stablePages(ListingSort sort, String expected) {
        ListingFilter filter = new ListingFilter(null, Set.of(), null, null, sort);

        List<String> codes = List.of(0, 1, 2).stream()
                .flatMap(page -> catalog.listings(CD, filter, PageQuery.of(page, 2)).items().stream())
                .map(ListingCardResponse::displayCode).toList();

        assertThat(codes).containsExactly(expected.split(" "));
    }

    @ParameterizedTest
    @ValueSource(strings = {" 锦江 ", "河畔", "a1", "青竹", "%", "隐藏"})
    @DisplayName("候选与结果使用同一规范化词和匹配顺序，百分号是普通字符")
    void suggestMatchesSearch(String query) {
        ListingSearchResponse result = catalog.search(CD, query, PAGE);
        List<ListingSuggestion> suggestions = catalog.suggest(CD, query);

        assertThat(result.keyword()).isEqualTo(query.strip());
        assertThat(suggestions).extracting(ListingSuggestion::displayCode)
                .containsExactlyElementsOf(result.results().items().stream().map(ListingCardResponse::displayCode).toList());
        long expected = switch (query.strip()) {
            case "锦江" -> 4;
            case "河畔", "a1" -> 3;
            case "青竹" -> 1;
            default -> 0;
        };
        assertThat(result.results().totalElements()).isEqualTo(expected);
    }

    @Test
    @DisplayName("精确编号优先于编号前缀与花名前缀")
    void ranksMatches() {
        assertThat(catalog.suggest(CD, "a1")).extracting(ListingSuggestion::displayCode)
                .containsExactly("A1", "A10", "C3");
    }

    @Test
    @DisplayName("城市出现超过十个匹配时只返回排在最前的十个候选")
    void capsSuggestions() {
        jdbc.sql("""
                INSERT INTO listing(city_code, display_code, district_id, stage_name, age, publish_status,
                                    compliance_status, compliance_verified_at, compliance_verified_by, published_at)
                SELECT 'cd', 'LIMIT-' || n, :district, '测试候选', 25, 'PUBLISHED', 'VERIFIED',
                       now(), 'fixture-reviewer', now() FROM generate_series(1, 12) n
                """).param("district", JINJIANG).update();

        List<ListingSuggestion> suggestions = catalog.suggest(CD, "LIMIT");
        ListingSearchResponse result = catalog.search(CD, "LIMIT", PageQuery.of(0, 10));

        assertThat(result.results().totalElements()).isEqualTo(12);
        assertThat(suggestions).hasSize(10).extracting(ListingSuggestion::displayCode)
                .containsExactlyElementsOf(result.results().items().stream().map(ListingCardResponse::displayCode).toList());
    }
}
