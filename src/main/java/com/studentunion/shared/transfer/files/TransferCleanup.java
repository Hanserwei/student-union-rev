package com.studentunion.shared.transfer.files;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.studentunion.shared.transfer.TransferProperties;
import com.studentunion.shared.transfer.job.TransferExecutionService;
import com.studentunion.shared.transfer.job.TransferJobReader;

/** 清除过期附件，以及进程在文件落盘与事务提交之间退出所遗留的孤立目录。 */
@Component
public final class TransferCleanup {
    private final TransferWorkspace files;
    private final TransferJobReader reader;
    private final TransferExecutionService jobs;
    private final TransferProperties config;
    private final Clock clock;

    TransferCleanup(TransferWorkspace files, TransferJobReader reader, TransferExecutionService jobs,
            TransferProperties config, Clock clock) {
        this.files = files;
        this.reader = reader;
        this.jobs = jobs;
        this.config = config;
        this.clock = clock;
    }

    /** 清扫已过保留期限的产物和未登记的上传残件，任务元数据继续保留。 */
    public void sweep() throws IOException {
        Instant cutoff = clock.instant().minus(config.retention());
        for (UUID id : reader.expired(cutoff)) {
            files.discard(id);
            jobs.expire(id);
        }
        try (DirectoryStream<Path> paths = Files.newDirectoryStream(files.root())) {
            for (Path path : paths) {
                try {
                    reclaim(path, cutoff);
                } catch (java.nio.file.NoSuchFileException completed) {
                    // 枚举目录与读取时间之间，工作线程可能已清理完毕。
                }
            }
        }
    }

    private void reclaim(Path path, Instant cutoff) throws IOException {
        if (!TransferWorkspace.owned(path)
                || Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toInstant().isAfter(cutoff))
            return;
        UUID id = UUID.fromString(path.getFileName().toString());
        if (id.toString().equals(path.getFileName().toString()) && !files.receiving(path)
                && reader.reclaimable(id, cutoff))
            files.discard(id);
    }
}
