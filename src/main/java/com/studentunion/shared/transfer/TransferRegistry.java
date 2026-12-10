package com.studentunion.shared.transfer;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.studentunion.shared.error.BusinessException;

/** 仅允许 Spring 容器注册的数据集，重复名称在启动时即被拒绝。 */
@Component
public class TransferRegistry {
    private final Map<String, LargeExportProvider> exports;
    private final Map<String, LargeImportHandler> imports;

    TransferRegistry(List<LargeExportProvider> exports, List<LargeImportHandler> imports) {
        this.exports = exports.stream()
                .collect(Collectors.toUnmodifiableMap(LargeExportProvider::dataset, Function.identity()));
        this.imports = imports.stream()
                .collect(Collectors.toUnmodifiableMap(LargeImportHandler::dataset, Function.identity()));
    }

    /** 解析白名单导出策略，未知数据集返回业务错误。 */
    public LargeExportProvider exporter(String name) {
        LargeExportProvider provider = exports.get(name);
        if (provider == null)
            throw new BusinessException("不支持该导出数据集");
        return provider;
    }

    /** 解析批写策略，只有已注册的业务能够接收导入。 */
    public LargeImportHandler importer(String name) {
        LargeImportHandler handler = imports.get(name);
        if (handler == null)
            throw new BusinessException("不支持该导入数据集");
        return handler;
    }
}
