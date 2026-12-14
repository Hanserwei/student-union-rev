package com.studentunion.catalog.infrastructure.bundle;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;

import com.studentunion.catalog.infrastructure.gallery.BundleMediaFile;
import com.studentunion.shared.error.BusinessException;

/** 单卷标准 ZIP 的目录守卫。先限制索引开销，再核对本地头、原始路径及 Unix 文件类型。 */
final class ZipDirectory {
    private static final int MAX_ENTRIES = 10_001;
    static final long MAX_TOTAL = 1L << 30;
    private static final int END_SIZE = 22;
    private static final int LOCAL_HEADER_SIZE = 30;

    private ZipDirectory() {}

    /** 512 MiB 的单卷不需要 ZIP64。限制目录自身长度，避免海量空条目先耗尽解码器内存。 */
    static ZipFile open(Path input) throws IOException {
        try (FileChannel channel = FileChannel.open(input)) {
            int expected = entryCount(channel);
            ZipFile zip = ZipFile.builder().setPath(input).setUseUnicodeExtraFields(false).get();
            try {
                checkEntries(zip, channel, expected);
                return zip;
            } catch (IOException | RuntimeException invalid) {
                zip.close();
                throw invalid;
            }
        }
    }

    private static int entryCount(FileChannel file) throws IOException {
        int size = (int) Math.min(file.size(), END_SIZE + 65535);
        ByteBuffer tail = read(file, file.size() - size, size);
        for (int i = size - END_SIZE; i >= 0; --i) {
            if (tail.getInt(i) != 0x06054b50 || i + END_SIZE + tail.getChar(i + 20) != size)
                continue;
            int count = tail.getChar(i + 10);
            long length = Integer.toUnsignedLong(tail.getInt(i + 12));
            long offset = Integer.toUnsignedLong(tail.getInt(i + 16));
            if (count > MAX_ENTRIES || count == 0 || count != tail.getChar(i + 8) || tail.getInt(i + 4) != 0
                    || length > (8L << 20) || offset + length != file.size() - size + i)
                throw new BusinessException("ZIP 条目数或目录大小超限，或不是标准单卷 ZIP");
            return count;
        }
        throw new BusinessException("ZIP 缺少完整中央目录");
    }

    /** 名称须在两个头中完全相同。拒绝可能被 ZIP 库转换为正斜杠的原始反斜杠。 */
    private static void checkEntries(ZipFile zip, FileChannel channel, int expected) throws IOException {
        Set<String> names = new HashSet<>();
        long total = 0;
        Enumeration<ZipArchiveEntry> entries = zip.getEntries();
        while (entries.hasMoreElements()) {
            ZipArchiveEntry entry = entries.nextElement();
            String name = entry.getName();
            if (!names.add(name) || names.size() > expected)
                throw new BusinessException("ZIP 包含重复路径或条目数量不一致");
            checkName(entry, channel);
            if (!zip.canReadEntryData(entry) || entry.getGeneralPurposeBit().usesEncryption()
                    || (entry.getMethod() != ZipEntry.STORED && entry.getMethod() != ZipEntry.DEFLATED))
                throw new BusinessException("ZIP 只支持未加密的存储或 Deflate 条目");
            long limit = name.equals(BundleSource.MANIFEST) ? BundleSource.MAX_INPUT : BundleMediaFile.VIDEO_LIMIT;
            if (entry.getSize() < 0 || entry.getSize() > limit || (entry.isDirectory() && entry.getSize() != 0)
                    || (total += entry.getSize()) > MAX_TOTAL)
                throw new BusinessException("ZIP 单文件或总解压字节数超限");
        }
        if (names.size() != expected || !names.contains(BundleSource.MANIFEST))
            throw new BusinessException("ZIP 目录数量不符或缺少根目录 manifest.json");
    }

    private static void checkName(ZipArchiveEntry entry, FileChannel channel) throws IOException {
        byte[] raw = entry.getRawName();
        String name = entry.getName();
        int kind = (int) (entry.getExternalAttributes() >>> 16) & 0170000;
        if (entry.isUnixSymlink() || (kind != 0 && kind != (entry.isDirectory() ? 0040000 : 0100000)))
            throw new BusinessException("ZIP 禁止符号链接及特殊文件");
        if (raw.length > 1024 || !Arrays.equals(raw, name.getBytes(StandardCharsets.UTF_8))
                || (!name.equals(BundleSource.MANIFEST) && !name.startsWith("assets/"))
                || name.contains("\\") || name.contains(":") || name.chars().anyMatch(Character::isISOControl))
            throw new BusinessException("ZIP 条目路径非法，仅允许 manifest.json 和 assets/ 相对路径");
        String path = entry.isDirectory() ? name.substring(0, name.length() - 1) : name;
        for (String part : path.split("/", -1)) {
            if (part.isBlank() || part.equals(".") || part.equals(".."))
                throw new BusinessException("ZIP 路径禁止空段或目录穿越");
        }
        ByteBuffer local = read(channel, entry.getLocalHeaderOffset(), LOCAL_HEADER_SIZE + raw.length);
        if (local.getInt(0) != 0x04034b50 || local.getChar(26) != raw.length
                || !Arrays.equals(raw, 0, raw.length, local.array(), LOCAL_HEADER_SIZE, local.capacity()))
            throw new BusinessException("ZIP 本地文件头与中央目录不一致");
    }

    private static ByteBuffer read(FileChannel file, long offset, int length) throws IOException {
        ByteBuffer bytes = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        while (bytes.hasRemaining()) {
            if (file.read(bytes, offset + bytes.position()) < 0)
                throw new BusinessException("ZIP 文件头不完整");
        }
        return bytes.flip();
    }
}
