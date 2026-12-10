package com.studentunion.shared.transfer.job;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** 短事务先取得任务行锁，再由 @Version 比较并保存状态，避免取消与批次提交交错。 */
interface TransferJobRepository extends CrudRepository<TransferJob, UUID> {
    @Query("SELECT * FROM admin_data_transfer_job WHERE id = :id FOR UPDATE")
    Optional<TransferJob> lock(UUID id);

    // 进度属于后台遥测，单独作条件更新。生命周期版本留给管理员取消，持续推进的任务也可用已读版本停止。
    @Modifying
    @Query("""
            UPDATE admin_data_transfer_job SET processed_rows = :count
            WHERE id = :id AND status = 'RUNNING' AND processed_rows <= :count
            """)
    int exportProgress(UUID id, long count);

    @Modifying
    @Query("""
            UPDATE admin_data_transfer_job SET processed_rows = processed_rows + :rows, failed_rows = failed_rows + :errors
            WHERE id = :id AND status = 'RUNNING'
            """)
    int importProgress(UUID id, int rows, int errors);
}
