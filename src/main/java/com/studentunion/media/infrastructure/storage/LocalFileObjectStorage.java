package com.studentunion.media.infrastructure.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.studentunion.media.application.MediaProperties;
import com.studentunion.media.domain.BinaryObjectStorage;

/** 私有凭证专用文件系统适配器，目录和对象仅允许本机服务账户访问。 */
@Component
final class LocalFileObjectStorage implements BinaryObjectStorage {

    private static final Pattern KEY = Pattern.compile("[0-9]{4}/(?:0[1-9]|1[0-2])/[a-f0-9-]{36}\\.(jpg|png|webp)");
    private static final Set<PosixFilePermission> PRIVATE_DIRECTORY = PosixFilePermissions.fromString("rwx------");
    private final Path root;

    LocalFileObjectStorage(MediaProperties properties) {
        root = properties.privateEvidenceRoot().toAbsolutePath().normalize();
    }

    @Override
    public void put(String objectKey, byte[] data) {
        try {
            Path target = resolve(objectKey);
            Files.createFile(target, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            try {
                Files.write(target, data, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            } catch (IOException exception) {
                Files.deleteIfExists(target);
                throw exception;
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("私有凭证存储失败", exception);
        }
    }

    @Override
    public void delete(String objectKey) {
        try {
            Files.deleteIfExists(resolve(objectKey));
        } catch (IOException exception) {
            throw new UncheckedIOException("无法清理未提交的私有凭证", exception);
        }
    }

    /** 规范化检查阻止路径穿越，逐层拒绝符号链接以避免合法形状的键指向根目录之外。 */
    private Path resolve(String objectKey) throws IOException {
        Path target = root.resolve(objectKey).normalize();
        if (!KEY.matcher(objectKey).matches() || !target.startsWith(root)) {
            throw new IllegalArgumentException("无效的私有对象键");
        }
        Path directory = root;
        ensurePrivateDirectory(directory);
        for (Path part : root.relativize(target.getParent())) {
            directory = directory.resolve(part);
            ensurePrivateDirectory(directory);
        }
        return target;
    }

    private void ensurePrivateDirectory(Path directory) throws IOException {
        Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(PRIVATE_DIRECTORY));
        // 创建属性只影响新目录。预先存在的宽松目录可被其他账户枚举或替换，必须在写入前拒绝。
        if (!PRIVATE_DIRECTORY.equals(Files.getPosixFilePermissions(directory, LinkOption.NOFOLLOW_LINKS))) {
            throw new IOException("私有目录需要仅属主可读写执行的权限");
        }
        if (!directory.toRealPath().equals(directory)) {
            throw new IOException("私有目录不得经过符号链接");
        }
    }
}
