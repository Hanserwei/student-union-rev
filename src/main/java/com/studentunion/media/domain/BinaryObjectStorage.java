package com.studentunion.media.domain;

/** 私有审核凭证的二进制对象端口。键由服务端生成，适配器独立绑定私有存储根。 */
public interface BinaryObjectStorage {

    /** 新建对象，遇到已有键必须失败以保留原有内容。 */
    void put(String objectKey, byte[] data);

    /** 有界读取，仅限服务端经授权或处理任务取得的对象键。 */
    byte[] read(String objectKey, int maxBytes);

    /** 在资产锁内核实原件可用；即使上一次物理销毁发生在事务崩溃前，也能识别已缺失的原件。 */
    boolean exists(String objectKey);

    /** 原子替换同一原件的审核预览，可在任务重试后重复执行。 */
    void savePreview(String originalKey, byte[] png);

    /** 将派生预览绑定到同一目录内的原件，不能作为公开资源 URL。 */
    static String previewKey(String originalKey) {
        return originalKey + ".preview.png";
    }

    /** 事务回滚时删除刚写入的对象，已不存在时幂等成功。 */
    void delete(String objectKey);
}
