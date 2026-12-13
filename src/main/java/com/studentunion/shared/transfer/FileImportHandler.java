package com.studentunion.shared.transfer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import org.springframework.core.io.Resource;

/** 结构化文件由业务模块解释，任务中心控制提交、取消和回执生命周期。 */
public non-sealed interface FileImportHandler extends ImportDataset {
    /** 只准保存经数据集校验的覆盖参数，禁止持久化任意请求参数。 */
    Map<String, String> options(Map<String, String> parameters);

    /** 返回服务器预置的 JSON 示例，无用户输入路径。 */
    Resource template();

    /** 流式消费任务专属原件，每个独立提交单元都须通过会话推进进度。
     * @throws IOException 输入文件或存储不可读
     */
    void read(Path input, FileImportSession session) throws IOException;
}
