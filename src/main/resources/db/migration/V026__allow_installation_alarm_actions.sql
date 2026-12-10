ALTER TABLE ad_session
    MODIFY COLUMN member_id BIGINT NULL;

ALTER TABLE alarm_deactivation_log
    MODIFY COLUMN member_id BIGINT NULL;
