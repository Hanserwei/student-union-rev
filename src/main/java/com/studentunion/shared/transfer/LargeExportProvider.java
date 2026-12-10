package com.studentunion.shared.transfer;

/** 业务模块暴露的导出策略，只能返回服务端定义的白名单投影。 */
public interface LargeExportProvider {
    /** 提交任务时使用的稳定数据集标识。 */
    String dataset();

    /** 投影须一行对应一个唯一标识，时间和标识在数据存续期间不可变。 */
    ExportProjection projection();
}
