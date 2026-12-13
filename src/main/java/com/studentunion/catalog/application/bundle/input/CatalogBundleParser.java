package com.studentunion.catalog.application.bundle.input;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.catalog.infrastructure.bundle.BundleSource;
import com.studentunion.shared.error.BusinessException;

/** 先验证文件完整性和单行预算，再读取配置及逐条档案，避免末尾语法错误导致前半包已落库。 */
public final class CatalogBundleParser {
    private static final Set<String> HEADER = Set.of("schemaVersion", "cityCode", "options", "dictionaries");
    private static final JsonMapper JSON = JsonMapper.builder(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(12).maxStringLength(32000)
                    .maxNameLength(128).maxNumberLength(32).maxTokenCount(30_000_000).build())
            .build())
            .disable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    private CatalogBundleParser() {}

    /**
     * 按任意 JSON 属性顺序读取清单，字典在 listings 之后也有效。
     * @throws BusinessException 格式、版本、预算或选项无效
     * @throws IOException 任务文件无法读取
     */
    public static CatalogBundleManifest manifest(BundleSource source, Map<String, String> query) throws IOException {
        try {
            checkStructure(source);
            ObjectNode header = JSON.createObjectNode();
            try (InputStream input = source.manifest(); JsonParser parser = JSON.createParser(input)) {
                parser.nextToken();
                while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                    String key = parser.currentName();
                    parser.nextToken();
                    if ("listings".equals(key))
                        parser.skipChildren();
                    else
                        header.set(key, parser.readValueAsTree());
                }
            }
            return CatalogBundleManifest.resolve(new BundleFields(header), query);
        } catch (JacksonException failure) {
            throw new BusinessException("manifest.json 语法错误、字段重复或结构超过限制");
        }
    }

    /** 在有界检查通过后，每次只物化一行。回执行号是从 1 开始的数组位置。
     * @throws IOException 任务文件无法打开
     */
    public static void listings(BundleSource source, BiConsumer<Integer, JsonNode> receive) throws IOException {
        try (InputStream input = source.manifest(); JsonParser parser = JSON.createParser(input)) {
            parser.nextToken();
            while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                String key = parser.currentName();
                parser.nextToken();
                if ("listings".equals(key)) {
                    int index = 0;
                    while (parser.nextToken() != JsonToken.END_ARRAY)
                        receive.accept(++index, parser.readValueAsTree());
                    return;
                }
                parser.skipChildren();
            }
        }
    }

    /** 在构造 JsonNode 前限制单项字节和令牌数，避免一个超大数组占满整个工作线程。 */
    private static void checkStructure(BundleSource source) throws IOException {
        try (InputStream input = source.manifest(); JsonParser parser = JSON.createParser(input)) {
            if (parser.nextToken() != JsonToken.START_OBJECT)
                throw new BusinessException("清单根节点必须是对象");
            boolean listings = false;
            while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                String name = parser.currentName();
                JsonToken token = parser.nextToken();
                if (HEADER.contains(name)) {
                    checkSize(parser, 8 << 20, 300_000);
                } else if ("listings".equals(name) && token == JsonToken.START_ARRAY) {
                    listings = true;
                    while (parser.nextToken() != JsonToken.END_ARRAY)
                        checkSize(parser, 2 << 20, 100_000);
                } else {
                    throw new BusinessException("不支持的清单字段或数据类型 " + name);
                }
            }
            if (!listings || parser.nextToken() != null)
                throw new BusinessException("清单必须包含 listings 数组且不能有尾随数据");
        }
    }

    private static void checkSize(JsonParser parser, int bytes, int tokens) {
        long start = parser.currentTokenLocation().getByteOffset();
        if (start < 0)
            throw new BusinessException("清单必须使用 UTF-8 编码");
        int depth = 0;
        int count = 0;
        do {
            JsonToken token = parser.currentToken();
            if (token.isStructStart())
                depth++;
            if (token.isStructEnd())
                depth--;
            // skipChildren 会跳过延迟解码的文本，必须在写入字典前确认行内所有字符串均符合长度限制。
            if (token == JsonToken.VALUE_STRING)
                parser.getString();
            if (parser.currentLocation().getByteOffset() - start > bytes || ++count > tokens)
                throw new BusinessException("清单单条档案或字典块超过容量限制");
            if (depth > 0 && parser.nextToken() == null)
                throw new BusinessException("清单结构不完整");
        } while (depth > 0);
    }
}
