package com.studentunion.catalog.application.bundle;

import java.nio.file.Path;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.catalog.application.bundle.input.BundleFields;
import com.studentunion.catalog.application.bundle.input.BundleListing;
import com.studentunion.catalog.domain.profile.ListingOffer;
import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("车库模板与第一版清单 Schema 使用相同的空值和报价边界")
class CatalogBundleSchemaTests {
    private static final JsonMapper JSON = JsonMapper.shared();
    private static final Schema SCHEMA = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
            .getSchema(JSON.readTree(Path.of("docs/catalog-bundle-v1.schema.json")));
    private final ObjectNode template = (ObjectNode) JSON.readTree(Path.of("src/main/resources/catalog/manifest.json"));
    private final ObjectNode row = (ObjectNode) template.at("/listings/0");

    @Test
    @DisplayName("完整下载模板符合 Schema，年龄可显式为空")
    void validatesTemplate() {
        assertThat(SCHEMA.validate(template)).isEmpty();
        assertThat(new BundleListing(new BundleFields(row)).profile().age()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"currency\":null", "\"serviceCount\":null", "\"serviceCount\":0",
            "\"serviceCount\":2147483648", "\"currency\":\"\""})
    @DisplayName("显式空值、非正次数和超过整数上限的次数同时被 Schema 与业务层拒绝")
    void rejectsInvalidOffers(String extra) {
        BundleListing input = listing("," + extra);

        assertThat(SCHEMA.validate(template)).isNotEmpty();
        assertThatThrownBy(input::offers).isInstanceOfAny(BusinessException.class, IllegalArgumentException.class);
    }

    @Test
    @DisplayName("字典序号显式为空时不得套用缺省序号")
    void rejectsNullOrder() {
        ObjectNode district = (ObjectNode) template.at("/dictionaries/districts/0");
        district.putNull("sortOrder");

        assertThat(SCHEMA.validate(template)).isNotEmpty();
        assertThatThrownBy(() -> new BundleFields(district).integer("sortOrder", 0))
                .isInstanceOf(BusinessException.class).hasMessageContaining("sortOrder");
    }

    @Test
    @DisplayName("报价省略币种与次数时采用 CNY 和一次")
    void defaultsWhenAbsent() {
        ListingOffer offer = listing("").offers().iterator().next();

        assertThat(SCHEMA.validate(template)).isEmpty();
        assertThat(offer.currency()).isEqualTo("CNY");
        assertThat(offer.serviceCount()).isOne();
    }

    @Test
    @DisplayName("有效币种与整数上界原样保留，可空时长不受影响")
    void acceptsMaximum() {
        ListingOffer offer = listing(",\"currency\":\"USD\",\"serviceCount\":2147483647,\"durationMinutes\":null")
                .offers().iterator().next();

        assertThat(SCHEMA.validate(template)).isEmpty();
        assertThat(offer.currency()).isEqualTo("USD");
        assertThat(offer.serviceCount()).isEqualTo(Integer.MAX_VALUE);
        assertThat(offer.durationMinutes()).isNull();
    }

    private BundleListing listing(String suffix) {
        row.set("offers", JSON.readTree("[{\"label\":\"示例\",\"priceAmount\":20" + suffix + "}]"));
        return new BundleListing(new BundleFields(row));
    }
}
