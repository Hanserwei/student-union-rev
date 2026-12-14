package com.studentunion.shared.transfer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.fesod.sheet.FesodSheet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.JsonNode;

import com.studentunion.shared.export.AdminExportResponses;
import com.studentunion.shared.export.writer.ExportWriter;
import com.studentunion.shared.transfer.files.TransferWorkspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Sql(scripts = "/transfer/speakers.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@DisplayName("真实发言采样批写与脏数据回执")
class TransferImportPersistenceTests extends TransferHttpFixture {
    private static final String[] HEAD = {"telegramUserId", "statDate", "messageCount", "sampledAt"};

    @ParameterizedTest
    @CsvSource({"JDBC_BATCH,csv,2020-01-02", "PG_UNNEST,xlsx,2020-01-03"})
    @DisplayName("5003 名真实会员跨批入库，较旧及同刻重放不覆盖最新值，坏行定位到原表并可下载")
    void importsDirtySample(String strategy, String format, String day) throws Exception {
        MockMultipartFile source = samples(format, day);
        UUID id = UUID
                .fromString(body(upload(source, strategy).andExpect(status().isAccepted())).required("id").asString());

        JsonNode view = finished(id);
        assertThat(view.required("status").asString()).isEqualTo("SUCCEEDED");
        assertThat(view.required("processedRows").asInt()).isEqualTo(5010);
        assertThat(view.required("failedRows").asInt()).isEqualTo(3);
        assertThat(jdbc.sql("SELECT count(*) FROM speech_daily_stat WHERE stat_date = CAST(? AS date)")
                .param(day).query(Long.class).single()).isEqualTo(5003);
        assertThat(jdbc.sql("""
                SELECT message_count FROM speech_daily_stat s JOIN user_account a ON a.id = s.user_id
                WHERE a.username = 'speaker1' AND s.stat_date = CAST(? AS date)
                """).param(day).query(Integer.class).single()).isEqualTo(7);

        byte[] bytes = mvc.perform(get(JOBS + "/" + id + "/errors")).andExpect(status().isOk())
                .andExpect(content().contentType(AdminExportResponses.XLSX))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsByteArray();
        List<Map<Integer, String>> errors = FesodSheet.read(new ByteArrayInputStream(bytes)).headRowNumber(0).sheet(0)
                .doReadSync();
        assertThat(errors).hasSize(4);
        int sheet = format.equals("xlsx") ? 2 : 1;
        int firstInvalid = format.equals("xlsx") ? 2009 : 5009;
        assertThat(errors.get(1)).containsEntry(0, Integer.toString(sheet))
                .containsEntry(1, Integer.toString(firstInvalid))
                .containsEntry(4, "'=坏值");
        assertThat(errors.get(2).get(6)).contains("绑定");
        assertThat(errors.get(3).get(6)).contains("已结算");
        try (var files = Files.list(volume.resolve(id.toString()))) {
            assertThat(files.map(path -> path.getFileName().toString()).filter(name -> !name.startsWith(".")))
                    .containsExactly("errors.xlsx");
        }
    }

    @ParameterizedTest
    @CsvSource({"csv,dryRun,true", "xlsx,dryRun,true", "csv,dryRun,false", "xlsx,cityCode,cd", "csv,unknown,true"})
    @DisplayName("表格误带预检或清单参数时不创建任务，也不改变发言统计")
    void rejectsUnsupportedOptions(String format, String name, String value) throws Exception {
        long jobsBefore = jdbc.sql("SELECT count(*) FROM admin_data_transfer_job").query(Long.class).single();
        MockMultipartFile file = singleSample(format, "2020-01-05");

        upload(file, Map.of(name, value)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("writeStrategy")));

        assertThat(jdbc.sql("SELECT count(*) FROM admin_data_transfer_job").query(Long.class).single())
                .isEqualTo(jobsBefore);
        assertThat(jdbc.sql("SELECT count(*) FROM speech_daily_stat WHERE stat_date = DATE '2020-01-05'")
                .query(Long.class).single()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"csv,2020-01-06", "xlsx,2020-01-07"})
    @DisplayName("不带参数的表格沿用默认写入策略")
    void usesDefaultStrategy(String format, String day) throws Exception {
        JsonNode task = body(upload(singleSample(format, day), Map.of()).andExpect(status().isAccepted()));

        assertThat(task.at("/params/writeStrategy").asString()).isEqualTo("JDBC_BATCH");
        JsonNode view = finished(UUID.fromString(task.required("id").asString()));
        assertThat(view.required("status").asString()).isEqualTo("SUCCEEDED");
        assertThat(view.required("failedRows").asInt()).isZero();
    }

    @Test
    @DisplayName("旧队列未保存 options 时按原表格策略完成，不写结构化导入审计")
    void resumesLegacyTask(@Autowired TransferWorkspace workspace) throws Exception {
        UUID id = UUID.randomUUID();
        MockMultipartFile file = singleSample("csv", "2020-01-08");
        workspace.receive(id, TransferFormat.CSV, file, bytes -> jdbc.sql("""
                INSERT INTO admin_data_transfer_job
                    (id, direction, dataset, format, params_json, file_size_bytes, created_by, trace_id, created_at)
                VALUES (?, 'IMPORT', 'speech-samples', 'CSV', '{"writeStrategy":"JDBC_BATCH"}', ?,
                        gen_random_uuid(), 'legacy', now())
                """).params(id, bytes).update());

        JsonNode view = finished(id);

        assertThat(view.required("status").asString()).isEqualTo("SUCCEEDED");
        assertThat(view.required("processedRows").asLong()).isOne();
        assertThat(jobs.detail(id).params().options()).isEmpty();
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log WHERE target_id = ? AND action = 'DATA_IMPORT_COMPLETED'
                """).param(id.toString()).query(Long.class).single()).isZero();
    }

    @Test
    @DisplayName("CSV 引号未闭合时任务整体失败并说明原因")
    void incompleteCsvCannotSucceed() throws Exception {
        String csv = String.join(",", HEAD) + "\n1,2020-01-01,3,\"2020-01-01T12:00:00Z";
        var file = new MockMultipartFile("file", "incomplete.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        UUID id = UUID.fromString(
                body(upload(file, "JDBC_BATCH").andExpect(status().isAccepted())).required("id").asString());
        JsonNode view = finished(id);

        assertThat(view.required("status").asString()).isEqualTo("FAILED");
        assertThat(view.required("errorMessage").asString()).contains("引号");
        assertThat(view.required("resultAvailable").asBoolean()).isFalse();
    }

    private static MockMultipartFile singleSample(String format, String day) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (ExportWriter writer = format.equals("csv")
                ? ExportWriter.csv(bytes, HEAD)
                : ExportWriter.xlsx(bytes, HEAD, 3001)) {
            writer.writeRow(new Object[]{1, day, 3, day + "T12:00:00Z"});
        }
        return new MockMultipartFile("file", "sample." + format, "application/octet-stream", bytes.toByteArray());
    }

    private static MockMultipartFile samples(String format, String day) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (ExportWriter writer = format.equals("csv")
                ? ExportWriter.csv(bytes, HEAD)
                : ExportWriter.xlsx(bytes, HEAD, 3001)) {
            for (int i = 1; i <= 5003; i++)
                writer.writeRow(new Object[]{i, day, i, day + "T12:00:00Z"});
            writer.writeRow(new Object[]{1, day, 2, day + "T11:00:00Z"});
            writer.writeRow(new Object[]{1, day, 7, day + "T13:00:00Z"});
            writer.writeRow(new Object[]{1, day, 9, day + "T13:00:00Z"});
            writer.writeRow(new Object[]{1, day, 8, day + "T12:30:00Z"});
            writer.writeRow(new Object[]{1, day, "=坏值", day + "T12:00:00Z"});
            writer.writeRow(new Object[]{6000, day, 1, day + "T12:00:00Z"});
            writer.writeRow(new Object[]{1, "2019-12-31", 1, day + "T12:00:00Z"});
        }
        return new MockMultipartFile("file", "sample." + format, "application/octet-stream", bytes.toByteArray());
    }
}
