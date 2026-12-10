package com.studentunion.shared.transfer.importing;

import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("大型 XLSX 共享字符串受管磁盘索引")
class FileSharedStringsTests {
    @Test
    @DisplayName("变长 UTF-8 字符串可按任意顺序重复引用")
    void randomAccess(@TempDir Path directory) throws Exception {
        try (var cache = FileSharedStrings.open(directory, () -> {
        })) {
            cache.put("中文🚲");
            cache.put("");
            cache.put("a".repeat(4096));
            cache.putFinished();

            assertThat(cache.get(2)).hasSize(4096);
            assertThat(cache.get(0)).isEqualTo("中文🚲");
            assertThat(cache.get(1)).isEmpty();
            assertThat(cache.get(0)).isEqualTo("中文🚲");
        }
    }
}
