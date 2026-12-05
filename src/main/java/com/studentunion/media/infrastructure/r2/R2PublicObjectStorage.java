package com.studentunion.media.infrastructure.r2;

import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.PublicObjectUpload;
import com.studentunion.media.StoredPublicObject;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ServiceUnavailableException;

/** 在 R2 专用公开 Bucket 内创建不可覆盖的对象，回执采用部署方配置的公开域名。 */
final class R2PublicObjectStorage implements PublicObjectStorage {
    private final S3Client client;
    private final String bucket;
    private final String publicUrlPrefix;

    R2PublicObjectStorage(S3Client client, String bucket, String publicBaseUrl) {
        this.client = client;
        this.bucket = bucket;
        this.publicUrlPrefix = publicBaseUrl.endsWith("/") ? publicBaseUrl : publicBaseUrl + "/";
    }

    @Override
    public StoredPublicObject put(PublicObjectUpload command) {
        String key = command.objectKey();
        // R2 在提交时原子检查 If-None-Match，多个实例并发上传也不能覆盖同名对象。
        PutObjectRequest request = PutObjectRequest.builder().bucket(bucket).key(key).ifNoneMatch("*")
                .contentType(command.contentType()).contentLength(command.sizeBytes())
                .cacheControl("public, max-age=31536000, immutable").build();
        try {
            client.putObject(request, RequestBody.fromInputStream(command.content(), command.sizeBytes()));
        } catch (S3Exception failure) {
            if (failure.statusCode() == 412 || hasError(failure, 409, "ConditionalRequestConflict")) {
                throw new ConflictException("公开媒体对象键写入冲突");
            }
            throw unavailable();
        } catch (SdkException failure) {
            throw unavailable();
        }
        return new StoredPublicObject(key, publicUrlPrefix + key);
    }

    @Override
    public void delete(String objectKey) {
        if (!PublicMediaUrl.isObjectKey(objectKey)) {
            throw new IllegalArgumentException("无效的公开对象键");
        }
        try {
            client.deleteObject(request -> request.bucket(bucket).key(objectKey));
        } catch (S3Exception failure) {
            // 对象缺失满足幂等删除，Bucket 缺失则是部署故障，须保留补偿失败语义。
            if (!hasError(failure, 404, "NoSuchKey")) {
                throw unavailable();
            }
        } catch (SdkException failure) {
            throw unavailable();
        }
    }

    private static boolean hasError(S3Exception failure, int status, String code) {
        return failure.statusCode() == status && failure.awsErrorDetails() != null
                && code.equals(failure.awsErrorDetails().errorCode());
    }

    /** SDK 错误可能携带供应商响应和签名诊断，仅将脱敏后的异常交给全局日志与响应层。 */
    private static ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException("R2 公开媒体存储暂不可用");
    }
}
