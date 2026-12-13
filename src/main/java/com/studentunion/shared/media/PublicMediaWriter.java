package com.studentunion.shared.media;

import java.io.InputStream;

import com.studentunion.shared.domain.PublicMediaUsage;

/** 业务事务内的公开文件写端口，只接收已实测且允许匿名读取的内容。 */
public interface PublicMediaWriter {
    /** 预检与实际写入使用同一部署限额，超限时拒绝该文件。 */
    void checkSize(InspectedMediaFile file);

    /**
     * 同步消费从头打开的同一份文件，返回长期公开地址。事务回滚只删除本次生成的对象。
     * @throws IllegalStateException 调用方没有开启业务事务
     */
    String put(PublicMediaUsage usage, InspectedMediaFile file, InputStream content);
}
