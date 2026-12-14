package com.studentunion.catalog.application.bundle.media;

/** 控制资料包单行的媒体校验、展开预算和实际写入。 */
public enum BundleMediaMode {
    /** 基本资料已有错误，仅补充独立的引用与签名错误，不占用后续行的展开预算。 */
    CHECK_ONLY,
    /** 模拟正式导入可到达的媒体读取，累计预算但不写入。 */
    PREVIEW,
    /** 在当前档案事务内认领暂存、读取 ZIP 原件并登记文件补偿。 */
    IMPORT
}
