package com.studentunion.shared.transfer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.export.ExportFormat;
import com.studentunion.shared.transfer.exporting.TransferExportFormats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("传输任务与下载附件的格式边界")
class TransferFormatTests {
    @ParameterizedTest
    @EnumSource(ExportFormat.class)
    @DisplayName("允许的导出格式往返后保持扩展名和媒体类型")
    void roundTrips(ExportFormat format) {
        TransferFormat transfer = TransferExportFormats.fromExport(format);

        assertThat(transfer.extension()).isEqualTo(format.extension());
        assertThat(TransferExportFormats.asExport(transfer)).isEqualTo(format);
    }

    @ParameterizedTest
    @EnumSource(value = TransferFormat.class, names = {"JSON", "ZIP"})
    @DisplayName("清单与资料包均不得成为下载成品")
    void rejectsImportOnly(TransferFormat format) {
        assertThatThrownBy(() -> TransferExportFormats.asExport(format)).isInstanceOf(BusinessException.class);
    }
}
