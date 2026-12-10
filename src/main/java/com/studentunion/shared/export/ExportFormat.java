package com.studentunion.shared.export;

import java.util.Locale;

import org.springframework.http.MediaType;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/** 同步台账下载支持的格式。查询参数、附件扩展名和审计值共用小写标识。 */
public enum ExportFormat {
    /** 既有客户端默认接收的 UTF-8 BOM 文本附件。 */
    CSV(MediaType.parseMediaType(AdminExportResponses.CSV + ";charset=UTF-8")),
    /** 具有独立工作表的 Office Open XML 工作簿。 */
    XLSX(MediaType.parseMediaType(AdminExportResponses.XLSX));

    private final MediaType mediaType;

    ExportFormat(MediaType mediaType) {
        this.mediaType = mediaType;
    }

    /** 从显式查询参数解析格式，未知格式须在访问数据库前拒绝。 */
    static ExportFormat parse(String value) {
        for (ExportFormat format : values()) {
            if (format.extension().equals(value))
                return format;
        }
        throw new BusinessException(ErrorCode.VALIDATION_FAILED, "导出格式仅支持 csv 或 xlsx");
    }

    /** 返回下载响应的完整媒体类型，CSV 显式声明 UTF-8。 */
    public MediaType mediaType() {
        return mediaType;
    }

    /** 返回不带点的文件扩展名。 */
    public String extension() {
        return name().toLowerCase(Locale.ROOT);
    }
}
