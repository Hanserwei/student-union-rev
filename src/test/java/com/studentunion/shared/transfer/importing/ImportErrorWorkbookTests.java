package com.studentunion.shared.transfer.importing;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.apache.fesod.sheet.FesodSheet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studentunion.shared.transfer.ImportRejection;
import com.studentunion.shared.transfer.ImportRow;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("流式错误回执")
class ImportErrorWorkbookTests {
    @TempDir
    Path directory;

    @Test
    @DisplayName("混入公式前缀的脏值按安全文本回读，并保留工作表序号与物理行号")
    void safeErrorLocation() throws Exception {
        Path path = directory.resolve("errors.xlsx");
        try (var receipt = new ImportErrorWorkbook(path, List.of("value"), 2)) {
            receipt.append(new ImportRejection(new ImportRow(2, 37, List.of("=错误")), "计数无效"));
            receipt.append(new ImportRejection(new ImportRow(2, 41, List.of("文本")), "计数无效"));
        }

        List<Map<Integer, String>> rows = FesodSheet.read(path.toFile()).headRowNumber(0).sheet(0).doReadSync();
        assertThat(rows.getLast().values()).containsExactly("2", "37", "'=错误", "计数无效");
        List<Map<Integer, String>> next = FesodSheet.read(path.toFile()).headRowNumber(0).sheet(1).doReadSync();
        assertThat(next.getLast().values()).containsExactly("2", "41", "文本", "计数无效");
    }

    @Test
    @DisplayName("整份输入均成功时工作目录不生成错误文件")
    void noEmptyAttachment() throws Exception {
        Path path = directory.resolve("errors.xlsx");
        try (var receipt = new ImportErrorWorkbook(path, List.of("value"), 100)) {
            assertThat(path).doesNotExist();
        }
        assertThat(path).doesNotExist();
    }
}
