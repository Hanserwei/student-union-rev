package com.studentunion.shared.transfer.web;

import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.WritableByteChannel;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.export.AdminExportResponses;
import com.studentunion.shared.transfer.FileImportHandler;
import com.studentunion.shared.transfer.TransferFormat;
import com.studentunion.shared.transfer.TransferRegistry;
import com.studentunion.shared.transfer.exporting.TransferExportFormats;
import com.studentunion.shared.transfer.files.TransferWorkspace;
import com.studentunion.shared.transfer.job.TransferJobReader;
import com.studentunion.shared.transfer.job.TransferJobView;

/** ADMIN 过滤链先鉴权，元数据放行后仅打开该任务已完成且仍在保留期内的附件。 */
@RestController
@RequestMapping("/api/v1/admin/data-transfer")
class TransferDownloadController {
    private static final String DESCRIPTION = "catalog-bundle 提供 schemaVersion 为 1 的 manifest.json。";
    private final TransferJobReader reader;
    private final TransferWorkspace files;
    private final TransferRegistry registry;

    TransferDownloadController(TransferJobReader reader, TransferWorkspace files, TransferRegistry registry) {
        this.reader = reader;
        this.files = files;
        this.registry = registry;
    }

    @Operation(operationId = "downloadAdminImportTemplate", summary = "下载导入清单示例", description = DESCRIPTION)
    @GetMapping(value = "/templates/{dataset}", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Resource> template(@PathVariable String dataset) {
        if (!(registry.importer(dataset) instanceof FileImportHandler handler))
            throw new ResourceNotFoundException("该数据集没有导入模板");
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("manifest.json").build().toString())
                .body(handler.template());
    }

    @Operation(operationId = "downloadAdminTransferResult", summary = "下载异步导出成品")
    @GetMapping(value = "/jobs/{id}/result", produces = {AdminExportResponses.CSV, AdminExportResponses.XLSX})
    void result(@PathVariable UUID id, HttpServletResponse response) throws IOException { send(id, false, response); }

    @Operation(operationId = "downloadAdminTransferErrors", summary = "下载导入逐行错误回执")
    @GetMapping(value = "/jobs/{id}/errors", produces = AdminExportResponses.XLSX)
    void errors(@PathVariable UUID id, HttpServletResponse response) throws IOException { send(id, true, response); }

    private void send(UUID id, boolean errors, HttpServletResponse response) throws IOException {
        TransferJobView job = reader.detail(id);
        if (!(errors ? job.errorsAvailable() : job.resultAvailable()))
            throw new ResourceNotFoundException("没有可下载的任务附件");
        TransferFormat format = errors ? TransferFormat.XLSX : job.format();
        try (FileChannel file = files.open(id, format, errors)) {
            long size = file.size();
            response.setContentType(TransferExportFormats.asExport(format).mediaType().toString());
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
