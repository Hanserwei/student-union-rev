package com.studentunion.media.infrastructure.publicstorage;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.PublicObjectUpload;
import com.studentunion.media.StoredPublicObject;
import com.studentunion.media.application.publicmedia.PublicStorageProperties;
import com.studentunion.media.domain.LocalPublicObjectReader;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.error.ServiceUnavailableException;

/** 单机公开对象适配器，扩展名在服务端确定，已发布的键永不覆盖。 */
final class LocalPublicObjectStorage implements PublicObjectStorage, LocalPublicObjectReader {
    private static final Logger log = LoggerFactory.getLogger(LocalPublicObjectStorage.class);
    private final LocalPublicDirectory directory;
    private final String urlPrefix;

    LocalPublicObjectStorage(PublicStorageProperties properties, Path evidenceRoot, Path memberRoot) {
        directory = new LocalPublicDirectory(properties.localRoot(), evidenceRoot, memberRoot);
        String baseUrl = properties.publicBaseUrl();
        urlPrefix = baseUrl == null ? PublicMediaUrl.LOCAL_PATH_PREFIX : baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
    }

    @Override
    public StoredPublicObject put(PublicObjectUpload command) {
        String key = command.objectKey();
        var stored = new StoredPublicObject(key, urlPrefix + key);
        try {
            Path destination = directory.resolve(key, true);
            Path staging = Files.createTempFile(destination.getParent(), ".upload-", ".tmp");
            try {
                copyExact(command.content(), command.sizeBytes(), staging);
                // 同目录硬链接一次性发布已关闭的完整文件；与 ATOMIC_MOVE 不同，存在同名对象必定失败。
                try {
                    Files.createLink(destination, staging);
                } catch (FileAlreadyExistsException duplicate) {
                    throw new ConflictException("公开媒体对象键已存在");
                }
            } finally {
                removeStaging(staging);
            }
            return stored;
        } catch (IOException | UnsupportedOperationException failure) {
            throw unavailable(failure);
        }
    }

    @Override
    public Resource read(String key) {
        if (!PublicMediaUrl.isObjectKey(key)) {
            throw missing();
        }
        try {
            Path file = directory.resolve(key, false);
            BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile()) {
                throw missing();
            }
            return new LocalPublicFileResource(file, attributes.size());
        } catch (NoSuchFileException missing) {
            throw missing();
        } catch (IOException failure) {
            throw unavailable(failure);
        }
    }

    @Override
    public void delete(String key) {
        try {
            Path file = directory.resolve(key, false);
            if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                throw new IOException("拒绝清理非普通公开对象");
            }
            Files.delete(file);
        } catch (NoSuchFileException absent) {
            // 幂等补偿可安全重试，不为缺失对象创建月份目录。
        } catch (IOException failure) {
            throw unavailable(failure);
        }
    }

    /** 严格核对输入长度，拒绝把截断内容或声明长度以外的数据写成正式对象。 */
    private static void copyExact(InputStream input, long size, Path staging) throws IOException {
        byte[] buffer = new byte[8192];
        try (OutputStream output = Files.newOutputStream(staging, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
            long remaining = size;
            while (remaining > 0) {
                int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (count < 0) {
                    throw new IOException("公开对象输入已截断");
                }
                output.write(buffer, 0, count);
                remaining -= count;
            }
            if (input.read() != -1) {
                throw new IOException("公开对象输入超出声明长度");
            }
        }
    }

    private static void removeStaging(Path staging) {
        try {
            Files.deleteIfExists(staging);
        } catch (IOException failure) {
            // 临时名不匹配公开路由；发布已成功时不能谎报失败、让调用方丢失正式对象键。
            log.error("公开媒体临时文件待清理 {}", staging, failure);
        }
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("未找到公开媒体");
    }

    private static ServiceUnavailableException unavailable(Exception failure) {
        var unavailable = new ServiceUnavailableException("公开媒体存储暂时不可用");
        unavailable.initCause(failure);
        return unavailable;
    }
}
