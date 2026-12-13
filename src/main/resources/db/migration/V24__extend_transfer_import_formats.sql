-- JSON 和 ZIP 只用于结构化导入，不能作为台账导出格式。
ALTER TABLE admin_data_transfer_job
    DROP CONSTRAINT admin_data_transfer_job_format_check,
    ADD CONSTRAINT admin_data_transfer_job_format_check
        CHECK (format IN ('CSV', 'XLSX') OR (direction = 'IMPORT' AND format IN ('JSON', 'ZIP')));
