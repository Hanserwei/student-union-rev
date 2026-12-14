package com.studentunion.catalog.application.bundle;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.catalog.application.bundle.input.BundleFields;
import com.studentunion.catalog.application.bundle.input.BundleListing;
import com.studentunion.catalog.application.bundle.input.CatalogBundleManifest;
import com.studentunion.catalog.application.bundle.input.CatalogBundleParser;
import com.studentunion.catalog.domain.listing.DistrictId;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.catalog.infrastructure.bundle.BundleSource;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.media.MediaFileFormat;

import static com.studentunion.catalog.application.bundle.BundleSamples.*;
import static org.assertj.core.api.Assertions.*;

@DisplayName("车库清单与安全归档")
class CatalogBundleParserTests {
    @TempDir
    Path folder;

    @Test
    @DisplayName("字典晚于档案仍可按顺序读取，显式参数优先且允许零岁")
    void readsJson() throws IOException {
        Path file = Files.writeString(folder.resolve("bundle.json"), manifest("""
                {"displayCode":"one","stageName":"甲","age":0},{"displayCode":"two","stageName":"乙"}
                """));
        var rows = new ArrayList<String>();

        try (BundleSource source = BundleSource.open(file, false)) {
            CatalogBundleManifest header = CatalogBundleParser.manifest(source,
                    Map.of("cityCode", "cq", "dryRun", "true"));
            CatalogBundleParser.listings(source, (i, row) -> rows.add(i + row.path("displayCode").asString()));

            assertThat(header.cityCode()).isEqualTo(new CityCode("cq"));
            assertThat(header.dryRun()).isTrue();
            assertThat(header.dictionaries().objects("tags")).hasSize(1);
            assertThat(rows).containsExactly("1one", "2two");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"schemaVersion\":2,\"cityCode\":\"cd\",\"listings\":[]}",
            "{\"schemaVersion\":1,\"cityCode\":\"cd\",\"listings\":[],\"listings\":[]}",
            "{\"schemaVersion\":1,\"cityCode\":\"cd\",\"listings\":[]} {}"})
    @DisplayName("拒绝版本错误、重复键、缺失数组或尾随输入")
    void rejectsMalformedManifest(String json) throws IOException {
        Path file = Files.writeString(folder.resolve("bundle.json"), json);

        try (BundleSource source = BundleSource.open(file, false)) {
            assertThatThrownBy(() -> CatalogBundleParser.manifest(source, Map.of()))
                    .isInstanceOf(BusinessException.class);
        }
    }

    @Test
    @DisplayName("显式空值不能使用清单媒体策略的默认值，即使提交时指定了覆盖策略")
    void rejectsNullMediaPolicy() throws IOException {
        Path file = Files.writeString(folder.resolve("bundle.json"), """
                {"schemaVersion":1,"cityCode":"cd","options":{"mediaPolicy":null},"listings":[]}
                """);

        try (BundleSource source = BundleSource.open(file, false)) {
            assertThatThrownBy(() -> CatalogBundleParser.manifest(source, Map.of("mediaPolicy", "ALL_PUBLIC")))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("mediaPolicy");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"../target", "/assets/x", "assets/../x", "assets/C:/x", "assets//x", "assets/bad.link",
            "assets/a\\b"})
    @DisplayName("拒绝路径穿越、空段、绝对路径、反斜杠与 Unix 符号链接")
    void unsafeName(String name) throws IOException {
        byte[] bytes = zip(manifest(""), Map.of(name, JPEG));
        // 压缩库创建 FAT 名称时会规范化反斜杠，在两份文件头中恢复原字节。
        if (name.contains("\\")) {
            for (int i = 1; i < bytes.length - 1; i++)
                if (bytes[i - 1] == 'a' && bytes[i] == '/' && bytes[i + 1] == 'b')
                    bytes[i] = '\\';
        }
        Path archive = Files.write(folder.resolve("bad.zip"), bytes);

        assertThatThrownBy(() -> BundleSource.open(archive, true)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("中央目录声明的条目数超限时在构建完整索引前拒绝")
    void excessiveEntries() throws IOException {
        byte[] bytes = archive(manifest(""));
        ByteBuffer tail = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        tail.putShort(bytes.length - 14, (short) 10002);
        tail.putShort(bytes.length - 12, (short) 10002);
        Path file = Files.write(folder.resolve("many.zip"), bytes);

        assertThatThrownBy(() -> BundleSource.open(file, true)).hasMessageContaining("条目数");
    }

    @Test
    @DisplayName("未引用的伪装图片也必须在资料包检查中报告")
    void unusedInvalidFile() throws IOException {
        Path file = Files.write(folder.resolve("unused.zip"),
                zip(manifest(""), Map.of("assets/wrong.jpg", new byte[16])));

        try (BundleSource source = BundleSource.open(file, true)) {
            assertThat(source.remainingIssues()).singleElement().asString().contains("assets/wrong.jpg");
        }
    }

    @Test
    @DisplayName("超长文本在第一遍扫描时即被发现，尚未开始同步字典")
    void largeText() throws IOException {
        Path file = Files.writeString(folder.resolve("large.json"),
                manifest("{\"displayCode\":\"" + "x".repeat(33000) + "\"}"));

        try (BundleSource source = BundleSource.open(file, false)) {
            assertThatThrownBy(() -> CatalogBundleParser.manifest(source, Map.of()))
                    .isInstanceOf(BusinessException.class);
        }
    }

    @Test
    @DisplayName("伪造解压长度的压缩条目无法绕过实际字节数预算")
    void inflatedLength() throws IOException {
        byte[] data = zip(manifest(""), Map.of(COVER, new byte[2 << 20]));
        ByteBuffer buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = data.length - 46; i >= 0; i--) {
            if (buffer.getInt(i) == 0x02014b50) {
                buffer.putInt(i + 24, 5);
                break;
            }
        }
        Path file = Files.write(folder.resolve("bomb.zip"), data);

        assertThatThrownBy(() -> BundleSource.open(file, true)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("图片解压超过 10 MiB 时即使签名有效也拒绝该素材")
    void imageLimit() throws IOException {
        byte[] inflated = java.util.Arrays.copyOf(JPEG, (10 << 20) + 1);
        Path file = Files.write(folder.resolve("image.zip"), zip(manifest(""), Map.of(COVER, inflated)));

        try (BundleSource source = BundleSource.open(file, true)) {
            assertThatThrownBy(() -> source.asset(COVER)).hasMessageContaining("体积");
        }
    }

    @Test
    @DisplayName("相同 img 扩展名分别识别为 JPEG 与 MP4，缺件按路径报错")
    void signatures() throws IOException {
        Path file = Files.write(folder.resolve("test.zip"), archive(manifest("")));

        try (BundleSource source = BundleSource.open(file, true)) {
            assertThat(source.asset(COVER).inspected().format()).isEqualTo(MediaFileFormat.JPEG);
            assertThat(source.asset(VIDEO).type()).isEqualTo(MediaType.VIDEO);
            assertThatThrownBy(() -> source.asset("assets/absent.img")).hasMessageContaining("bundlePath");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"age\":-1", "\"age\":1.5", "\"heightCm\":0", "\"heightCm\":-1",
            "\"publishStatus\":\"PUBLISHED\"",
            "\"compliance_verified_at\":null", "\"version\":0", "\"offers\":[{\"label\":\"A\",\"priceAmount\":0}]",
            "\"contacts\":[{\"channel\":\"QQ\",\"displayLabel\":\"示例\",\"externalUrl\":\"http://example.org\"}]"})
    @DisplayName("拒绝状态注入及不符合档案、报价与联系入口领域约束的值")
    void domainRules(String extra) {
        assertThatThrownBy(() -> draft(extra)).isInstanceOfAny(BusinessException.class, IllegalArgumentException.class);
    }

    @Test
    @DisplayName("空白链接派生不可用，非人民币报价不参与最低价且年龄可省略")
    void defaults() {
        Listing listing = draft("""
                "contacts":[{"channel":"WECHAT","displayLabel":"示例","externalUrl":" "}],
                "offers":[{"label":"甲","priceAmount":200},{"label":"乙","priceAmount":2,"currency":"USD"}]
                """);

        assertThat(listing.profile().age()).isNull();
        assertThat(listing.minPriceAmount()).isEqualTo(200);
        assertThat(listing.offers()).allMatch(offer -> offer.serviceCount() == 1);
        assertThat(listing.contacts()).allMatch(item -> !item.available() && item.externalUrl() == null);
    }

    private static Listing draft(String extra) {
        var fields = new BundleFields(
                JsonMapper.shared().readTree("{\"displayCode\":\"A1\",\"stageName\":\"样本\"," + extra + "}"));
        var input = new BundleListing(fields);
        Listing draft = Listing.draft(new CityCode("cd"), fields.required("displayCode"),
                new DistrictId(UUID.randomUUID()), input.profile());
        draft.replaceOffers(input.offers());
        draft.replaceContacts(input.contacts());
        return draft;
    }
}
