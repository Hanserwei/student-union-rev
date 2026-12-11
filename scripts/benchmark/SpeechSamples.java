package benchmark;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.apache.fesod.sheet.ExcelWriter;
import org.apache.fesod.sheet.FesodSheet;
import org.apache.fesod.sheet.support.ExcelTypeEnum;
import org.apache.fesod.sheet.write.metadata.WriteSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/** 向两种流式编码器发送同一批文本单元格，保留非法值供真实导入器逐行拒绝。 */
final class SpeechSamples {
    private static final List<List<String>> HEAD = List.of(List.of("telegramUserId"), List.of("statDate"),
            List.of("messageCount"), List.of("sampledAt"));
    private static final LocalDate FIRST_DAY = LocalDate.of(2024, 1, 1);
    private static final int BUFFER_ROWS = 1000;

    /** 参数由 generate.sh 校验。最多一百万数据行加一行表头，均在单张工作表内。 */
    static void main(String[] args) {
        Path directory = Path.of(args[0]);
        int rows = Integer.parseInt(args[1]);
        int members = Integer.parseInt(args[2]);
        long dirtyRows = (long) rows * Integer.parseInt(args[3]) / 10_000;
        LocalDate firstDay = FIRST_DAY.plusDays(args.length > 4 ? Integer.parseInt(args[4]) : 0);

        try (ExcelWriter csv = writer(directory, ExcelTypeEnum.CSV);
                ExcelWriter xlsx = writer(directory, ExcelTypeEnum.XLSX)) {
            // ZIP 时间由 SOURCE_DATE_EPOCH 固定，工作簿自身的创建日期需要另外设置。
            var workbook = (SXSSFWorkbook) xlsx.writeContext().writeWorkbookHolder().getWorkbook();
            var metadata = workbook.getXSSFWorkbook().getProperties().getCoreProperties();
            var created = Optional.of(Date.from(Instant.parse("2024-01-01T00:00:00Z")));
            metadata.setCreated(created);
            metadata.setModified(created);

            WriteSheet csvSheet = FesodSheet.writerSheet(0, "samples").build();
            WriteSheet xlsxSheet = FesodSheet.writerSheet(0, "samples").build();
            List<List<String>> batch = new ArrayList<>(BUFFER_ROWS);
            for (int i = 1; i <= rows; i++) {
                // 此素数大于最大文件行数，与任一行数互质。置换可均匀打散拒绝行且精确命中配额。
                long slot = ((i - 1L) * 2_147_483_647 + 7919) % rows;
                batch.add(sample(i, members, firstDay, slot < dirtyRows ? (int) (slot % 3) + 1 : 0));
                if (batch.size() == BUFFER_ROWS || i == rows) {
                    csv.write(batch, csvSheet);
                    xlsx.write(batch, xlsxSheet);
                    batch.clear();
                }
            }
        }
    }

    private static ExcelWriter writer(Path directory, ExcelTypeEnum type) {
        return FesodSheet.write(directory.resolve("speech-samples" + type.getValue()).toFile())
                .excelType(type).charset(StandardCharsets.UTF_8).withBom(false)
                .inMemory(false).head(HEAD).build();
    }

    private static List<String> sample(int i, int members, LocalDate firstDay, int errorKind) {
        long telegram = 7_000_000_001L + (i - 1) % members;
        String date = firstDay.plusDays((i - 1) / members % 28).toString();
        String sampledAt = date + "T12:00:00Z";
        int count = i * 37 % 2001;

        switch (errorKind) {
            case 1 -> date = "invalid-date";
            case 2 -> count = -1;
            case 3 -> telegram = 9_000_000_000L + i;
        }
        return List.of(Long.toString(telegram), date, Integer.toString(count), sampledAt);
    }
}
