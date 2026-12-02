-- ============================================================
-- sy3 数据库增量初始化脚本（方案 A：复用 + 增量，幂等可执行）
-- 适用库：mybatis（与 jsj2434 / hospital-registration 共用）
-- 原则：只新增/补列，不 DROP、不破坏既有业务表与数据
-- ============================================================

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS `sy3_add_column_if_absent`;
DROP PROCEDURE IF EXISTS `sy3_add_index_if_absent`;

DELIMITER $$

CREATE PROCEDURE `sy3_add_column_if_absent`(
    IN p_table VARCHAR(64),
    IN p_column VARCHAR(64),
    IN p_definition VARCHAR(512)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = p_table
          AND COLUMN_NAME = p_column
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE `', p_table, '` ADD COLUMN `', p_column, '` ', p_definition);
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$

CREATE PROCEDURE `sy3_add_index_if_absent`(
    IN p_table VARCHAR(64),
    IN p_index VARCHAR(64),
    IN p_index_def VARCHAR(512)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = p_table
          AND INDEX_NAME = p_index
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE `', p_table, '` ADD ', p_index_def);
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$

DELIMITER ;

-- 1. doctor_department 增量：补一句话简介 dept_desc 与 dept_name 索引
CALL sy3_add_column_if_absent('doctor_department', 'dept_desc', 'VARCHAR(255) NULL COMMENT ''科室简介'' AFTER `dept_name`');
CALL sy3_add_index_if_absent('doctor_department', 'idx_dept_name', 'INDEX `idx_dept_name` (`dept_name`)');

UPDATE `doctor_department` SET `dept_desc` = '冠心病、高血压、心律失常与心力衰竭诊治' WHERE `id` = 1 AND (`dept_desc` IS NULL OR `dept_desc` = '');
UPDATE `doctor_department` SET `dept_desc` = '儿童常见呼吸、消化疾病及生长发育保健' WHERE `id` = 2 AND (`dept_desc` IS NULL OR `dept_desc` = '');
UPDATE `doctor_department` SET `dept_desc` = '呼吸系统、消化系统、内分泌及慢病综合管理' WHERE `id` = 3 AND (`dept_desc` IS NULL OR `dept_desc` = '');
UPDATE `doctor_department` SET `dept_desc` = '普外科微创手术、急腹症及创伤外科处理' WHERE `id` = 4 AND (`dept_desc` IS NULL OR `dept_desc` = '');
UPDATE `doctor_department` SET `dept_desc` = '头痛眩晕、脑血管病、睡眠障碍及癫痫诊疗' WHERE `id` = 5 AND (`dept_desc` IS NULL OR `dept_desc` = '');
UPDATE `doctor_department` SET `dept_desc` = '湿疹皮炎、痤疮脱发、过敏性及感染性皮肤病' WHERE `id` = 6 AND (`dept_desc` IS NULL OR `dept_desc` = '');

-- 2. doctor_info 增量：幂等确保 specialty 与 user_id 存在
CALL sy3_add_column_if_absent('doctor_info', 'specialty', 'VARCHAR(200) NULL COMMENT ''专业专长'' AFTER `title`');
CALL sy3_add_column_if_absent('doctor_info', 'user_id', 'BIGINT NULL COMMENT ''关联 sys_user.id'' AFTER `department_id`');
CALL sy3_add_index_if_absent('doctor_info', 'uk_doctor_user_id', 'UNIQUE INDEX `uk_doctor_user_id` (`user_id`)');

UPDATE `doctor_info` SET `specialty` = '冠心病介入治疗、顽固性高血压及心律失常' WHERE `id` = 1 AND (`specialty` IS NULL OR `specialty` = '');
UPDATE `doctor_info` SET `specialty` = '小儿反复呼吸道感染、哮喘及婴幼儿消化调理' WHERE `id` = 2 AND (`specialty` IS NULL OR `specialty` = '');
UPDATE `doctor_info` SET `specialty` = '消化内科疑难杂症、糖尿病及代谢综合征' WHERE `id` = 3 AND (`specialty` IS NULL OR `specialty` = '');
UPDATE `doctor_info` SET `specialty` = '腹腔镜胆囊切除、甲状腺及胃肠微创外科' WHERE `id` = 6 AND (`specialty` IS NULL OR `specialty` = '');
UPDATE `doctor_info` SET `specialty` = '脑卒中二级预防、偏头痛及帕金森病诊治' WHERE `id` = 7 AND (`specialty` IS NULL OR `specialty` = '');
UPDATE `doctor_info` SET `specialty` = '特应性皮炎、银屑病及激光医学美容' WHERE `id` = 8 AND (`specialty` IS NULL OR `specialty` = '');
UPDATE `doctor_info` SET `specialty` = '儿童过敏性疾病与矮小症内分泌干预' WHERE `id` IN (9, 10) AND (`specialty` IS NULL OR `specialty` = '');

-- 3. sys_user / sys_user_role 增量：补 doctor2 与 patient2（密码均为 1234 的 BCrypt）
INSERT IGNORE INTO `sys_role` (`id`, `name`) VALUES
  (1, 'ADMIN'),
  (2, 'DOCTOR'),
  (3, 'PATIENT');

INSERT IGNORE INTO `sys_user` (`username`, `password`, `enabled`) VALUES
  ('doctor2',  '$2a$10$dvbBAoR4dJwgGdQJ0OSH/.3oXtz9xYM2Cg2y75koed/rRxa3TiFVm', 1),
  ('patient2', '$2a$10$I.5OOfuTYGUHnVBoxiCire9W0O2TwYEnfEf48XopWtXZIVqUkunc2', 1);

INSERT IGNORE INTO `sys_user_role` (`user_id`, `role_id`)
SELECT u.`id`, r.`id`
FROM `sys_user` u
JOIN `sys_role` r ON r.`name` = 'DOCTOR'
WHERE u.`username` = 'doctor2';

INSERT IGNORE INTO `sys_user_role` (`user_id`, `role_id`)
SELECT u.`id`, r.`id`
FROM `sys_user` u
JOIN `sys_role` r ON r.`name` = 'PATIENT'
WHERE u.`username` = 'patient2';

-- 绑定医生账号与医生档案（doctor -> 张伟 id=1，doctor2 -> 李娜 id=2）
UPDATE `doctor_info`
SET `user_id` = (SELECT `id` FROM `sys_user` WHERE `username` = 'doctor' LIMIT 1)
WHERE `id` = 1 AND `user_id` IS NULL;

UPDATE `doctor_info`
SET `user_id` = (SELECT `id` FROM `sys_user` WHERE `username` = 'doctor2' LIMIT 1)
WHERE `id` = 2 AND `user_id` IS NULL;

-- 4. 新建排班号源表 sy3_schedule
CREATE TABLE IF NOT EXISTS `sy3_schedule` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '排班主键',
  `doctor_id`  INT         NOT NULL COMMENT '医生ID，关联 doctor_info.id',
  `visit_date` DATE        NOT NULL COMMENT '出诊日期',
  `slot`       VARCHAR(16) NOT NULL COMMENT '就诊时段：AM(上午)/PM(下午)',
  `total`      INT         NOT NULL DEFAULT 10 COMMENT '总号源数',
  `remaining`  INT         NOT NULL DEFAULT 10 COMMENT '剩余号源数',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_doctor_date_slot` (`doctor_id`, `visit_date`, `slot`),
  INDEX `idx_visit_date` (`visit_date`),
  CONSTRAINT `fk_sy3_schedule_doctor` FOREIGN KEY (`doctor_id`) REFERENCES `doctor_info` (`id`)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_sy3_remaining_non_neg` CHECK (`remaining` >= 0 AND `remaining` <= `total`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='sy3 医生排班与号源表';

-- 5. 新建预约记录表 sy3_appointment（含生成列防同患者并发重复预约，同时支持取消后重约）
CREATE TABLE IF NOT EXISTS `sy3_appointment` (
  `id`              BIGINT      NOT NULL AUTO_INCREMENT COMMENT '预约主键',
  `appointment_no`  VARCHAR(32) NOT NULL COMMENT '预约号',
  `patient_user_id` BIGINT      NOT NULL COMMENT '患者用户ID，关联 sys_user.id',
  `doctor_id`       INT         NOT NULL COMMENT '医生ID，关联 doctor_info.id',
  `schedule_id`     BIGINT      NOT NULL COMMENT '排班ID，关联 sy3_schedule.id',
  `visit_date`      DATE        NOT NULL COMMENT '就诊日期',
  `slot`            VARCHAR(16) NOT NULL COMMENT '就诊时段：AM/PM',
  `status`          VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/COMPLETED/CANCELLED',
  `active_flag`     TINYINT     GENERATED ALWAYS AS (IF(`status` = 'PENDING', 1, NULL)) STORED COMMENT '有效占位标记：仅 PENDING 为 1，其余为 NULL',
  `created_at`      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
  `updated_at`      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_appointment_no` (`appointment_no`),
  UNIQUE KEY `uk_active_patient_slot` (`patient_user_id`, `doctor_id`, `visit_date`, `slot`, `active_flag`),
  INDEX `idx_patient_created` (`patient_user_id`, `created_at`),
  INDEX `idx_doctor_date_status` (`doctor_id`, `visit_date`, `status`),
  CONSTRAINT `fk_sy3_appt_patient`  FOREIGN KEY (`patient_user_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_sy3_appt_doctor`   FOREIGN KEY (`doctor_id`)       REFERENCES `doctor_info` (`id`),
  CONSTRAINT `fk_sy3_appt_schedule` FOREIGN KEY (`schedule_id`)     REFERENCES `sy3_schedule` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='sy3 患者预约挂号记录表';

-- 6. 种子排班数据：今天 + 未来 7 天主要出诊医生 AM/PM 排班
INSERT IGNORE INTO `sy3_schedule` (`doctor_id`, `visit_date`, `slot`, `total`, `remaining`)
SELECT d.`id`, DATE_ADD(CURDATE(), INTERVAL n.`d` DAY), s.`slot`,
       CASE WHEN d.`id` = 1 AND n.`d` = 1 AND s.`slot` = 'PM' THEN 1 ELSE 10 END,
       CASE WHEN d.`id` = 1 AND n.`d` = 1 AND s.`slot` = 'PM' THEN 1 ELSE 10 END
FROM (SELECT 1 AS id UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8) d
CROSS JOIN (SELECT 0 AS d UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7) n
CROSS JOIN (SELECT 'AM' AS slot UNION ALL SELECT 'PM') s;

DROP PROCEDURE IF EXISTS `sy3_add_column_if_absent`;
DROP PROCEDURE IF EXISTS `sy3_add_index_if_absent`;
