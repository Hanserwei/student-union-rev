package com.studentunion.media.infrastructure.publicstorage;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

import com.studentunion.shared.domain.PublicMediaUrl;

/** 本地写入、读取与删除共用的目录边界。部署时由服务账户独占根目录的写权限。 */
final class LocalPublicDirectory {
    private final Path root;

    LocalPublicDirectory(Path publicRoot, Path evidenceRoot, Path memberRoot) {
        root = publicRoot.toAbsolutePath().normalize();
        try {
            // 私有根可能尚未创建或经已存在的软链接别名配置，两种情形均须检查真实位置。
            Path canonical = canonical(root);
            if (!canonical.equals(root) || overlaps(canonical, canonical(evidenceRoot))
                    || overlaps(canonical, canonical(memberRoot))) {
                throw new IllegalArgumentException("公开媒体根目录须独立于审核凭证和会员实拍目录，且不能经过符号链接");
            }
        } catch (IOException failure) {
            throw new IllegalArgumentException("无法核验公开媒体目录边界", failure);
        }
    }

    /** 写入可以从已核验的父目录逐层建目录；读和删始终没有创建目录的副作用。 */
    Path resolve(String key, boolean createDirectories) throws IOException {
        if (!PublicMediaUrl.isObjectKey(key)) {
            throw new IllegalArgumentException("无效的公开媒体对象键");
        }
        Path target = root.resolve(key);
        Path parent = target.getParent();
        if (createDirectories) {
            ensureDirectory(parent);
        }
        if (!parent.equals(parent.toRealPath())) {
            throw new NoSuchFileException("公开目录经过符号链接");
        }
        return target;
    }

    private static Path canonical(Path path) throws IOException {
        return path.toFile().getCanonicalFile().toPath();
    }

    private static boolean overlaps(Path first, Path second) {
        return first.startsWith(second) || second.startsWith(first);
    }

    /** 不能直接 createDirectories，否则缺失的末级目录可能被创建在链接指向的私有源站内。 */
    private static void ensureDirectory(Path directory) throws IOException {
        try {
            BasicFileAttributes attributes = Files.readAttributes(directory, BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isDirectory() || !directory.equals(directory.toRealPath())) {
                throw new IOException("公开目录包含非目录或符号链接");
            }
        } catch (NoSuchFileException missing) {
            ensureDirectory(directory.getParent());
            try {
                Files.createDirectory(directory);
            } catch (FileAlreadyExistsException concurrent) {
                // 同一月份可同时接收多个上传，只有竞争方实际建成无链接目录时才能继续。
                if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                        || !directory.equals(directory.toRealPath())) {
                    throw concurrent;
                }
            }
        }
    }
}
