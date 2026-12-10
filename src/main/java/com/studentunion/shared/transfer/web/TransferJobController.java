package com.studentunion.shared.transfer.web;

import java.io.IOException;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.transfer.ImportWriteStrategy;
import com.studentunion.shared.transfer.job.TransferJobReader;
import com.studentunion.shared.transfer.job.TransferJobView;
import com.studentunion.shared.transfer.job.TransferStatus;
import com.studentunion.shared.web.PageParameters;

@RestController
@RequestMapping("/api/v1/admin/data-transfer/jobs")
class TransferJobController {
    private final TransferSubmissionService submissions;
    private final TransferJobReader reader;

    TransferJobController(TransferSubmissionService submissions, TransferJobReader reader) {
        this.submissions = submissions;
        this.reader = reader;
    }

    @Operation(operationId = "submitAdminTransferExport", summary = "提交异步导出", description = "支持 audit-logs 和 users，按审计发生或会员创建的 UTC 时间筛选。")
    @PostMapping("/exports")
    @ResponseStatus(HttpStatus.ACCEPTED)
    TransferJobView export(@Valid @RequestBody TransferExportRequest request) { return submissions.export(request); }

    @Operation(operationId = "submitAdminTransferImport", summary = "上传异步导入文件", description = "speech-samples 接受 UTF-8 CSV 或 XLSX。每张表首行为 telegramUserId、statDate、messageCount、sampledAt。采样时刻使用 ISO-8601。")
    @PostMapping(value = "/imports/{dataset}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    TransferJobView upload(@PathVariable String dataset, @RequestPart MultipartFile file,
            @RequestParam(required = false) @Nullable ImportWriteStrategy writeStrategy) throws IOException {
        return submissions.upload(dataset, file, writeStrategy);
    }

    @Operation(operationId = "listAdminTransferJobs", summary = "按状态和创建人分页查询任务")
    @GetMapping
    PageResult<TransferJobView> list(@RequestParam(required = false) @Nullable TransferStatus status,
            @RequestParam(required = false) @Nullable UUID createdBy, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reader.list(status, createdBy, PageParameters.of(page, size));
    }

    @Operation(operationId = "getAdminTransferJob", summary = "读取任务进度和附件可用性")
    @GetMapping("/{id}")
    TransferJobView detail(@PathVariable UUID id) { return reader.detail(id); }

    @Operation(operationId = "cancelAdminTransferJob", summary = "按版本取消任务", description = "已提交的导入批次保留，后续批次停止。")
    @PostMapping("/{id}/cancel")
    TransferJobView cancel(@PathVariable UUID id, @Valid @RequestBody TransferCancelRequest request) {
        return submissions.cancel(id, request.expectedVersion());
    }
}
