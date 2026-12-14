package com.studentunion.shared.transfer.files;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.function.LongFunction;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.studentunion.shared.error.ContentTooLargeException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.error.ServiceUnavailableException;
import com.studentunion.shared.transfer.TransferFormat;
import com.studentunion.shared.transfer.TransferProperties;

/** 工作卷只接受服务端 UUID 和固定叶文件名，原始文件名及数据库中的路径均不会参与寻址。 */
@Component
public class TransferWorkspace {
    /** 错误回执固定为节点一写入器生成的 XLSX。 */
    public static final String ERRORS = "errors.xlsx";
    private static final String MARKER = ".transfer-job";
    private static final Set<PosixFilePermission> PRIVATE = PosixFilePermissions.fromString("rwx------");
    private final Path root;
    private final long uploadLimit;
    private final Semaphore uploads;

    TransferWorkspace(TransferProperties config) throws IOException {
        Path path = config.workDirectory().toAbsolutePath().normalize();
        Files.createDirectories(path, PosixFilePermissions.asFileAttribute(PRIVATE));
        root = path.toRealPath();
        if (!root.equals(path) || !Files.getPosixFilePermissions(root).equals(PRIVATE)) {
            throw new IOException("传输工作目录须由服务账号独占（0700），路径不能经过符号链接");
        }
        uploadLimit = config.maxUploadSize().toBytes();
        uploads = new Semaphore(config.importConcurrency());
    }

    /** 仅供清扫器枚举受管目录的直接子项。 */
    public Path root() { return root; }

    /**
     * 获取当前服务账号可用的工作卷字节数，供接收前检查。其他进程仍可能并发使用同一卷。
     * @throws IOException 文件系统无法返回容量
     */
    public long usableBytes() throws IOException {
        return Files.getFileStore(root).getUsableSpace();
    }

    /** 新建本任务独占的子目录，已有目录或符号链接一律拒绝。 */
    public Path create(UUID id) throws IOException {
        Path directory = Files.createDirectory(root.resolve(id.toString()),
                PosixFilePermissions.asFileAttribute(PRIVATE));
        try {
            Files.createFile(directory.resolve(MARKER));
            return directory;
        } catch (IOException failure) {
            Files.delete(directory);
            throw failure;
        }
    }

    /** 定位已有工作目录，拒绝符号链接和非目录对象。 */
    public Path directory(UUID id) {
        Path directory = root.resolve(id.toString());
        if (!owned(directory))
            throw new ResourceNotFoundException("任务文件不存在");
        return directory;
    }

    /** 在接收配额内落盘并登记任务。输入文件的锁覆盖提交间隙，过期清理不会误删慢速上传。 */
    public <T> T receive(UUID id, TransferFormat format, MultipartFile file, LongFunction<T> register)
            throws IOException {
        if (file.getSize() > uploadLimit)
            throw new ContentTooLargeException("文件超过导入上传上限");
        if (!uploads.tryAcquire())
            throw new ServiceUnavailableException("正在接收其他导入文件，请稍后重试");
        try {
            // 任务数不代表磁盘容量。这里只做即时检查，不能取代实际写入失败时的文件补偿。
            if (file.getSize() > usableBytes()) {
                throw new ServiceUnavailableException("传输工作目录剩余空间不足，请稍后重试");
            }
            Path input = create(id).resolve(inputName(format));
            try (FileChannel channel = FileChannel.open(input, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                    FileLock lock = channel.lock();
                    InputStream in = file.getInputStream()) {
                long bytes = in.transferTo(Channels.newOutputStream(channel));
                if (bytes > uploadLimit)
                    throw new ContentTooLargeException("文件超过导入上传上限");
                return register.apply(bytes);
            } catch (IOException | RuntimeException failure) {
                discard(id);
                throw failure;
            }
        } finally {
            uploads.release();
        }
    }

    /** 核对未登记目录内是否仍有接收者，释放文件锁后清扫器还须复核数据库状态。 */
    public boolean receiving(Path directory) throws IOException {
        for (TransferFormat format : TransferFormat.values()) {
            Path input = directory.resolve(inputName(format));
            if (!Files.isRegularFile(input, LinkOption.NOFOLLOW_LINKS))
                continue;
            try (FileChannel channel = FileChannel.open(input, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                    FileLock lock = channel.tryLock()) {
                if (lock == null)
                    return true;
            } catch (OverlappingFileLockException active) {
                return true;
            } catch (java.nio.file.NoSuchFileException completed) {
                // 另一线程已完成导入，最终是否清理由持久化任务状态决定。
            }
        }
        return false;
    }

    /** 仅打开该任务的指定公开产物，叶文件同样禁止跟随符号链接。 */
    public FileChannel open(UUID id, TransferFormat format, boolean errors) throws IOException {
        Path path = directory(id).resolve(errors ? ERRORS : resultName(format));
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new ResourceNotFoundException("任务附件已过期或不存在");
        try {
            return FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
        } catch (java.nio.file.NoSuchFileException expired) {
            throw new ResourceNotFoundException("任务附件已过期或不存在");
        }
    }

    /** 任务完成、取消、回收均以同一目录为边界，递归清理时不跟随任何链接。 */
    public void discard(UUID id) {
        Path directory = root.resolve(id.toString());
        if (!owned(directory))
            return;
        // 最后删除归属标记。中途遇到 I/O 故障时，后续清扫仍能识别并重试该目录。
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path entry : entries) {
                if (!entry.getFileName().toString().equals(MARKER))
                    removeTree(entry);
            }
        } catch (java.nio.file.NoSuchFileException alreadyRemoved) {
            return;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        try {
            Files.deleteIfExists(directory.resolve(MARKER));
            Files.deleteIfExists(directory);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** 只清扫本服务显式登记过的目录，保留误放到工作卷里的其他 UUID 目录。 */
    static boolean owned(Path directory) {
        return Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                && Files.isRegularFile(directory.resolve(MARKER), LinkOption.NOFOLLOW_LINKS);
    }

    /** 取得跨进程工作卷独占权。持锁者才能运行、恢复或清扫任务。 */
    public @Nullable FileLock tryOwn() throws IOException {
        FileChannel channel = FileChannel.open(root.resolve(".dispatcher.lock"), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        try {
            FileLock lock = channel.tryLock();
            if (lock != null)
                return lock;
        } catch (OverlappingFileLockException ownedInProcess) {
            // 同一 JVM 中的另一个应用上下文仍持有此卷。
        } catch (IOException failure) {
            channel.close();
            throw failure;
        }
        channel.close();
        return null;
    }

    /** 编码器关闭后，释放该任务的共享字符串索引与工作表临时文件。 */
    public void discardScratch(UUID id) {
        removeTree(directory(id).resolve("scratch"));
    }

    private static void removeTree(Path directory) {
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS))
            return;
        try {
            Files.walkFileTree(directory, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) throws IOException {
                    Files.deleteIfExists(path);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path path, @Nullable IOException failure) throws IOException {
                    if (failure != null)
                        throw failure;
                    Files.deleteIfExists(path);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** 导出成品叶名称。 */
    public static String resultName(TransferFormat format) { return "result." + format.extension(); }

    /** 上传原件叶名称，永远不会交给下载端点。 */
    public static String inputName(TransferFormat format) {
        return "input." + format.extension();
    }
}
