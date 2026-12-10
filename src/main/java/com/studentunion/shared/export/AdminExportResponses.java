package com.studentunion.shared.export;

import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.function.IntFunction;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.studentunion.shared.error.BusinessException;

/** 为管理端提供受审计的同步台账下载，数据库游标和网络传输各自独立关闭。 */
@Component
public class AdminExportResponses {
    /** 既有客户端使用的默认附件媒体类型。 */
    public static final String CSV = "text/csv";

    /** XLSX 工作簿的附件媒体类型。 */
    public static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    /** 各导出台账共用的历史审计动作，供查询筛选。 */
    public static final String AUDIT_ACTION = ExportAudit.ACTION;

    private final ExportSnapshot snapshot;
    private final ExportAudit audit;

    AdminExportResponses(ExportSnapshot snapshot, ExportAudit audit) {
        this.snapshot = snapshot;
        this.audit = audit;
    }

    /**
     * 在发送首字节前完成行数校验与独立审计，慢速下载不占用数据库事务。
     * @param response 当前管理员请求的响应
     * @param module 产生该台账的业务模块
     * @param dataset 服务端指定的台账标识，也是附件的文件名前缀
     * @param requestedFormat 请求中的小写格式标识，省略时由端点传入 csv
     * @param query 根据给定 SQL 行数上限生成查询，只能选择该端点允许导出的列
     * @throws BusinessException 格式未知或数据行数超过配置的同步配额
     * @throws IOException 临时文件或响应流不可写
     */
    public void send(HttpServletResponse response, String module, String dataset, String requestedFormat,
            IntFunction<JdbcClient.StatementSpec> query) throws IOException {
        ExportFormat format = ExportFormat.parse(requestedFormat);
        String suffix = "." + format.extension();
        Path temp = Files.createTempFile("admin-export-", suffix);
        // DELETE_ON_CLOSE 在支持的平台打开即解除目录项；finally 也覆盖打开文件失败的路径。
        try (FileChannel file = FileChannel.open(temp, StandardOpenOption.READ, StandardOpenOption.WRITE,
                StandardOpenOption.DELETE_ON_CLOSE)) {
            int count = snapshot.write(Channels.newOutputStream(file), format, query);
            audit.record(module, dataset, format, count);
            file.position(0);
            response.setContentType(format.mediaType().toString());
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                    .filename(dataset + suffix).build().toString());
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setContentLengthLong(file.size());
            Channels.newInputStream(file).transferTo(response.getOutputStream());
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
