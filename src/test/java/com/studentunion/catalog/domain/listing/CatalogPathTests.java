package com.studentunion.catalog.domain.listing;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.catalog.domain.collection.ListingCollection;
import com.studentunion.catalog.domain.collection.RuleMode;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.shared.domain.CityCode;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("档案及专区写入的路径可达性")
class CatalogPathTests {

    private static final CityCode CITY = new CityCode("cd");
    private static final DistrictId DISTRICT = new DistrictId(UUID.randomUUID());
    private static final ListingProfile PROFILE = new ListingProfile("示例", "河边", "测试", 23, "", false, null, null, null, null);

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "a b", ".", "..", "a/b", "a\\b", "a;b", "a%b", "a?b", "a#b", "a\nb"})
    @DisplayName("路径必须作为一个完整的普通段传递")
    void rejectsUnroutableSegments(String segment) {
        assertThatThrownBy(() -> Listing.draft(CITY, segment, DISTRICT, PROFILE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ListingCodeAlias(CITY, segment)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> collection(segment)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"filters", "search", "suggest"})
    @DisplayName("车库固定端点只与当前展示编号冲突，旧号与专区可使用相同段名")
    void reservesOnlyConflictingListingRoutes(String segment) {
        Listing listing = Listing.draft(CITY, "A01", DISTRICT, PROFILE);

        assertThatThrownBy(() -> listing.rename(segment)).isInstanceOf(IllegalArgumentException.class);
        assertThatCode(() -> listing.rememberLegacyCode(segment)).doesNotThrowAnyException();
        assertThatCode(() -> collection(segment)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"legacy", "Search", "成都-壹号_A1.02~", "0099", "A+B", "A@B", "中文e\u0301"})
    @DisplayName("中文、常用编号和长度不同的路由均能作为当前展示编号")
    void acceptsCommonListingCodes(String segment) {
        assertThatCode(() -> Listing.draft(CITY, segment, DISTRICT, PROFILE)).doesNotThrowAnyException();
    }

    private static ListingCollection collection(String slug) {
        return new ListingCollection(UUID.randomUUID(), CITY, slug, "精选", "", null, RuleMode.MANUAL, 0);
    }
}
