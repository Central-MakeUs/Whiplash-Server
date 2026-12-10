ALTER TABLE device ADD COLUMN time_zone VARCHAR(64) NULL;

ALTER TABLE alarm
    MODIFY COLUMN member_id BIGINT NULL,
    ADD COLUMN device_id BIGINT NULL,
    ADD COLUMN client_alarm_id BINARY(16) NULL,
    ADD CONSTRAINT fk_alarm_device FOREIGN KEY (device_id) REFERENCES device (id),
    ADD CONSTRAINT uk_alarm_device_client UNIQUE (device_id, client_alarm_id);
