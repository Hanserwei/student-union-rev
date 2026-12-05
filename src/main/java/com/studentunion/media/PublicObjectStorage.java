package com.studentunion.media;

import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ServiceUnavailableException;

/**
 * PUBLIC 媒体的厂商无关写端口。实现必须使用独占的公开 Bucket 或本地根目录；
 * 私有凭证、会员实拍及其访问凭据永远不进入此端口。
 */
public interface PublicObjectStorage {

    /**
     * 按给定类型和精确字节数创建新对象。实现须在返回前读完流，原子发布，不覆盖已有键；
     * 失败时清理本次未完成的对象。输入流由调用方关闭。
     *
     * @return 实际写入的同一对象键及长期有效的公开地址。外部地址须为无凭据、无查询和片段的绝对 HTTPS URL
     * @throws ConflictException 对象键已存在
     * @throws ServiceUnavailableException 存储无法完成写入
     */
    StoredPublicObject put(PublicObjectUpload command);

    /**
     * 按服务端签发的键删除公开对象，键已不存在时也视为成功。
     *
     * @throws IllegalArgumentException 对象键不属于公开媒体命名空间
     * @throws ServiceUnavailableException 存储无法完成删除
     */
    void delete(String objectKey);
}
