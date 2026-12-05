package com.studentunion.media;

import java.util.UUID;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 报告提交时的私有凭证认领证明。令牌仅可在有效期内使用一次。
 *
 * @param assetId 本次认领的私有审核资产 UUID
 * @param claimToken 上传时取得的一次性不透明令牌，最多 128 个字符，仅用于将资产绑定到报告
 */
public record ReviewEvidenceClaim(
        @NotNull UUID assetId,
        @NotBlank @Size(max = 128) String claimToken) {

    /** 避免调试或异常日志输出认领密钥。 */
    @Override
    public String toString() {
        return "ReviewEvidenceClaim[assetId=" + assetId + "]";
    }
}
