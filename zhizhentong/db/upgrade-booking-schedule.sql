-- 已按原有结构运行的 MySQL 库执行一次。全新库的建表脚本已包含此列。
ALTER TABLE booking_order ADD COLUMN doctor_schedule_id BIGINT NULL;
