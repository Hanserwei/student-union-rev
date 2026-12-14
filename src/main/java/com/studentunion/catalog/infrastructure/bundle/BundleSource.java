package com.studentunion.catalog.infrastructure.bundle;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.io.input.BoundedInputStream;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.infrastructure.gallery.BundleMediaFile;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ContentTooLargeException;

/** 只保留文件索引和签名元数据。所有条目（包括未引用文件）均在首个写事务之前流式核对。 */
public final class BundleSource implements AutoCloseable {
    static final String MANIFEST = "manifest.json";
    static final long MAX_INPUT = 512L << 20;
    private final Set<String> reported = new HashSet<>();
    private long materializedBytes;
    private final Path path;
    private final @Nullable ZipFile zip;
    private final Map<String, BundleMediaFile> media = new HashMap<>();
    private final Map<String, String> invalid = new HashMap<>();

    private BundleSource(Path path, @Nullable ZipFile zip) {
        this.path = path;
        this.zip = zip;
    }

    /**
     * 校验输入预算并打开受管文件。魔数错误按引用行报告，结构破损则拒绝整包。
     * @throws BusinessException ZIP 结构、完整性或容量不合规
     * @throws IOException 工作卷不可读
     */
    public static BundleSource open(Path path, boolean archive) throws IOException {
        if (Files.size(path) > MAX_INPUT)
            throw new BusinessException("资料包超过 512 MiB");
        if (!archive)
            return new BundleSource(path, null);
        try {
            ZipFile zip = ZipDirectory.open(path);
            var source = new BundleSource(path, zip);
            try {
                Enumeration<ZipArchiveEntry> entries = zip.getEntries();
                while (entries.hasMoreElements())
                    source.inspect(zip, entries.nextElement());
                return source;
            } catch (RuntimeException | IOException failure) {
                zip.close();
                throw failure;
            }
        } catch (IOException | IllegalArgumentException failure) {
            throw new BusinessException("ZIP 文件损坏或格式不受支持");
        }
    }

    /** 每次从头读取同一原件，允许 JSON 字段任意排序。 */
    public InputStream manifest() throws IOException {
        return zip == null ? Files.newInputStream(path) : zip.getInputStream(zip.getEntry(MANIFEST));
    }

    /** 仅允许引用经过签名检查的普通文件。 */
    public BundleMediaFile asset(String name) {
        BundleMediaFile file = media.get(name);
        if (file == null) {
            if (invalid.containsKey(name))
                reported.add(name);
            throw new BusinessException(invalid.getOrDefault(name, "缺少 bundlePath 对应文件") + "：" + name);
        }
        return file;
    }

    /** 未被档案行定位的无效媒体也需要出现在回执中，不重复报告已有错误。 */
    public List<String> remainingIssues() {
        return invalid.keySet().stream().filter(name -> !reported.contains(name)).sorted()
                .map(name -> invalid.get(name) + "：" + name).toList();
    }

    /**
     * 在实际或模拟打开原件前扣除展开字节。后续文件或档案失败也不返还已读取的额度。
     * @throws BusinessException 本次展开超出剩余容量，此时预算保持不变
     */
    public void reserve(BundleMediaFile file) {
        long bytes = file.inspected().sizeBytes();
        if (bytes > ZipDirectory.MAX_TOTAL - materializedBytes) {
            throw new BusinessException("资料包重复媒体引用的累计大小超限");
        }
        materializedBytes += bytes;
    }

    /** 重开已校验的条目，调用方同步消费并关闭。 */
    public InputStream content(String name) throws IOException {
        asset(name);
        ZipFile archive = Objects.requireNonNull(zip);
        return archive.getInputStream(archive.getEntry(name));
    }

    /** 解压到第一个超出声明的字节即停止，避免攻击者伪造中央目录绕开累计上限。 */
    private void inspect(ZipFile archive, ZipArchiveEntry entry) throws IOException {
        String name = entry.getName();
        try (var buffer = BoundedInputStream.builder().setInputStream(archive.getInputStream(entry))
                .setMaxCount(entry.getSize() + 1).get();
                var checked = new CheckedInputStream(buffer, new CRC32())) {
            if (!entry.isDirectory() && !name.equals(MANIFEST)) {
                try {
                    media.put(name, BundleMediaFile.inspect(checked));
                } catch (BusinessException | ContentTooLargeException invalidMedia) {
                    invalid.put(name, invalidMedia.getMessage());
                }
            }
            checked.transferTo(OutputStream.nullOutputStream());
            if (buffer.getCount() != entry.getSize() || checked.getChecksum().getValue() != entry.getCrc())
                throw new BusinessException("ZIP 实际长度或 CRC 校验不符");
        }
    }

    /** 任务释放原件前关闭归档文件描述符。 */
    @Override
    public void close() throws IOException {
        if (zip != null)
            zip.close();
    }
}
