package com.studentunion.media.domain;

/** 私有审核凭证的二进制对象端口。键由服务端生成，适配器独立绑定私有存储根。 */
public interface BinaryObjectStorage {

    /** 新建对象，遇到已有键必须失败以保留原有内容。 */
    void put(String objectKey, byte[] data);

    /** 事务回滚时删除刚写入的对象，已不存在时幂等成功。 */
    void delete(String objectKey);
}
