package com.studentunion.shared.transfer.web;

import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.WritableByteChannel;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.export.AdminExportResponses;
import com.studentunion.shared.export.ExportFormat;
import com.studentunion.shared.transfer.files.TransferWorkspace;
import com.studentunion.shared.transfer.job.TransferJobReader;
import com.studentunion.shared.transfer.job.TransferJobView;

/** ADMIN 过滤链先鉴权，元数据放行后仅打开该任务已完成且仍在保留期内的附件。 */
@RestController
@RequestMapping("/api/v1/admin/data-transfer/jobs/{id}")
class TransferDownloadController {
    private final TransferJobReader reader;
    private final TransferWorkspace files;

    TransferDownloadController(TransferJobReader reader, TransferWorkspace files) {
        this.reader = reader;
        this.files = files;
    }

    @Operation(operationId = "downloadAdminTransferResult", summary = "下载异步导出成品")
    @GetMapping(value = "/result", produces = {AdminExportResponses.CSV, AdminExportResponses.XLSX})
    void result(@PathVariable UUID id, HttpServletResponse response) throws IOException { send(id, false, response); }

    @Operation(operationId = "downloadAdminTransferErrors", summary = "下载导入逐行错误回执")
    @GetMapping(value = "/errors", produces = AdminExportResponses.XLSX)
    void errors(@PathVariable UUID id, HttpServletResponse response) throws IOException { send(id, true, response); }

    private void send(UUID id, boolean errors, HttpServletResponse response) throws IOException {
        TransferJobView job = reader.detail(id);
        if (!(errors ? job.errorsAvailable() : job.resultAvailable()))
            throw new ResourceNotFoundException("没有可下载的任务附件");
        ExportFormat format = errors ? ExportFormat.XLSX : job.format();
        try (FileChannel file = files.open(id, format, errors)) {
            long size = file.size();
            response.setContentType(format.mediaType().toString());
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                    .filename(job.dataset() + (errors ? "-errors" : "") + "." + format.extension()).build().toString());
            response.setContentLengthLong(size);
            WritableByteChannel client = Channels.newChannel(response.getOutputStream());
            for (long sent = 0; sent < size;) {
                long n = file.transferTo(sent, size - sent, client);
                if (n == 0) {
                    Channels.newInputStream(file.position(sent)).transferTo(response.getOutputStream());
                    break;
                }
                sent += n;
            }
        }
    }
}
