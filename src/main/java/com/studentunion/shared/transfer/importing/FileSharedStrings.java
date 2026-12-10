package com.studentunion.shared.transfer.importing;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import org.apache.fesod.sheet.cache.ReadCache;
import org.apache.fesod.sheet.context.AnalysisContext;

/** 大型共享字符串表以顺序数据文件和定宽偏移索引保存，读取单元格只载入其引用的字符串。 */
final class FileSharedStrings implements ReadCache, AutoCloseable {
    private final DataOutputStream offsets;
    private final DataOutputStream values;
    private final RandomAccessFile index;
    private final RandomAccessFile data;
    private final Runnable checkpoint;
    private long offset;
    private int entries;

    private FileSharedStrings(RandomAccessFile index, RandomAccessFile data, Runnable checkpoint) {
        this.index = index;
        this.data = data;
        this.checkpoint = checkpoint;
        offsets = new DataOutputStream(new BufferedOutputStream(Channels.newOutputStream(index.getChannel())));
        values = new DataOutputStream(new BufferedOutputStream(Channels.newOutputStream(data.getChannel())));
    }

    static FileSharedStrings open(Path directory, Runnable checkpoint) throws IOException {
        var index = new RandomAccessFile(directory.resolve("strings.idx").toFile(), "rw");
        try {
            return new FileSharedStrings(index, new RandomAccessFile(directory.resolve("strings.bin").toFile(), "rw"),
                    checkpoint);
        } catch (IOException failure) {
            index.close();
            throw failure;
        }
    }

    @Override
    public void init(AnalysisContext context) {}

    @Override
    public void put(String value) {
        if (entries++ % 2000 == 0)
            checkpoint.run();
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        try {
            offsets.writeLong(offset);
            values.writeInt(bytes.length);
            values.write(bytes);
            offset += Integer.BYTES + (long) bytes.length;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @Override
    public String get(Integer key) {
        try {
            index.seek(key.longValue() * Long.BYTES);
            data.seek(index.readLong());
            byte[] bytes = new byte[data.readInt()];
            data.readFully(bytes);
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @Override
    public void putFinished() {
        try {
            offsets.flush();
            values.flush();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @Override
    public void destroy() {
        // 外层 try-with-resources 同时覆盖 Fesod 尚未完成初始化便终止的情况。
    }

    @Override
    public void close() throws IOException {
        try (index; data; offsets; values) {
            // 任务工作目录在所有句柄关闭后统一清扫。
        }
    }
}
