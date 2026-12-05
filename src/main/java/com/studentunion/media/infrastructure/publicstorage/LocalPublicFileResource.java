package com.studentunion.media.infrastructure.publicstorage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.util.Iterator;
import java.util.Set;

import org.springframework.core.io.AbstractResource;

/** Spring MVC 可重复打开的分段响应资源；打开时按目录句柄逐层限定路径。 */
final class LocalPublicFileResource extends AbstractResource {
    private final Path file;
    private final long size;

    LocalPublicFileResource(Path file, long size) {
        this.file = file;
        this.size = size;
    }

    @Override
    public String getDescription() {
        return "本站公开媒体";
    }

    @Override
    public long contentLength() {
        return size;
    }

    @Override
    public InputStream getInputStream() throws IOException {
        // Range 响应可能在控制器返回后再次打开文件，逐级 NOFOLLOW 避免期间更换目录链接。
        try (DirectoryStream<Path> anchor = Files.newDirectoryStream(file.getRoot())) {
            if (anchor instanceof SecureDirectoryStream<Path> secure) {
                return openRelative(secure, file.iterator());
            }
            // 不提供目录句柄的平台依赖服务账户独占写权限；打开前重新检查所有路径组件。
            if (!file.equals(file.toRealPath())) {
                throw new IOException("公开媒体路径已变更");
            }
            return Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
        }
    }

    private static InputStream openRelative(SecureDirectoryStream<Path> parent, Iterator<Path> parts) throws IOException {
        Path next = parts.next();
        if (!parts.hasNext()) {
            return Channels.newInputStream(parent.newByteChannel(next, Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)));
        }
        try (SecureDirectoryStream<Path> child = parent.newDirectoryStream(next, LinkOption.NOFOLLOW_LINKS)) {
            return openRelative(child, parts);
        }
    }
}
