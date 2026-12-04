package com.studentunion.media.infrastructure.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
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

    private static final Pattern KEY = Pattern.compile("[0-9]{4}/(?:0[1-9]|1[0-2])/[a-f0-9-]{36}\\.(jpg|png|webp)(?:\\.preview\\.png)?");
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
    public byte[] read(String objectKey, int maxBytes) {
        try (InputStream input = Files.newInputStream(resolve(objectKey), LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(Math.addExact(maxBytes, 1));
            if (bytes.length > maxBytes) {
                throw new IOException("对象超过读取上限");
            }
            return bytes;
        } catch (IOException failure) {
            throw new UncheckedIOException("私有对象读取失败", failure);
        }
    }

    @Override
    public boolean exists(String objectKey) {
        try {
            return Files.readAttributes(resolve(objectKey), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS)
                    .isRegularFile();
        } catch (NoSuchFileException missing) {
            return false;
        } catch (IOException failure) {
            throw new UncheckedIOException("无法核对私有原件", failure);
        }
    }

    @Override
    public void savePreview(String originalKey, byte[] png) {
        try {
            Path destination = resolve(BinaryObjectStorage.previewKey(originalKey));
            Path temporary = Files.createTempFile(destination.getParent(), ".review-", ".tmp",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            try {
                Files.write(temporary, png, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("审核预览写入失败", failure);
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
