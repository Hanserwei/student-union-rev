package com.studentunion.catalog.application.bundle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;

/** 源文件故意不提供真实后缀，确保识别只依靠签名。 */
final class BundleSamples {
    static final byte[] JPEG = HexFormat.of().parseHex("ffd8ffe000104a46494600010100000100010000ffd9");
    static final byte[] MP4 = HexFormat.of().parseHex("000000186674797069736f6d0000020069736f6d");
    static final String COVER = "assets/cover.img";
    static final String VIDEO = "assets/clip.img";
    static final String GALLERY = """
            [{"declaredType":"IMAGE","bundlePath":"assets/cover.img"},{"bundlePath":"assets/clip.img"}]
            """;

    private BundleSamples() {}

    static String manifest(String rows) {
        return """
                {"schemaVersion":1,"cityCode":"cd","listings":[%s],
                 "options":{"autoCreateDictionaries":true,"fallbackDistrictCode":"d1"},
                 "dictionaries":{"districts":[{"code":"d1","name":"成华区","sortOrder":9}],
                  "tagGroups":[{"code":"g1","name":"硬件"}],
                  "tags":[{"code":"t1","groupCode":"g1","name":"示例"}]}}
                """.formatted(rows);
    }

    static byte[] archive(String manifest) throws IOException {
        return zip(manifest, Map.of(COVER, JPEG, VIDEO, MP4));
    }

    static byte[] zip(String manifest, Map<String, byte[]> entries) throws IOException {
        var output = new ByteArrayOutputStream();
        try (var zip = new ZipArchiveOutputStream(output)) {
            add(zip, "manifest.json", manifest.getBytes(StandardCharsets.UTF_8));
            for (var item : entries.entrySet())
                add(zip, item.getKey(), item.getValue());
        }
        return output.toByteArray();
    }

    private static void add(ZipArchiveOutputStream zip, String name, byte[] data) throws IOException {
        var entry = new ZipArchiveEntry(name);
        entry.setUnixMode(name.endsWith(".link") ? 0120777 : 0100644);
        zip.putArchiveEntry(entry);
        zip.write(data);
        zip.closeArchiveEntry();
    }
}
