ALTER TABLE alarm_delete_log
    MODIFY COLUMN member_id BIGINT NULL,
    ADD COLUMN request_device_id VARCHAR(100) NULL;
