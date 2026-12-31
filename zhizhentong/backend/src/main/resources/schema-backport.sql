-- ============================================================
-- 智诊通 · 大作业功能回补 schema（H2 语法，兼容 MySQL）
-- 来自 zhidao/master 2026-12-02～12-24 新增能力：
--   管理员院区范围 / 家庭成员 / 自测指标 / 用药计划 /
--   医患随访与消息 / 院方队列快照
-- 约定：不新增 doctor_profile（沿用现有 doctor 表）、
--       不新增 brief_share（扩展现有 doctor_brief_token）、
--       不覆盖现有 doctor_schedule 结构。
-- ============================================================

-- ---------------- 管理员院区范围 ----------------
-- 空绑定 = 平台管理员（可看全部院区）；有绑定 = 院区管理员（只能看绑定院区）。
CREATE TABLE IF NOT EXISTS sys_admin_hospital (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  admin_user_id BIGINT       NOT NULL COMMENT '管理员 user_id',
  hospital_code VARCHAR(32)  NOT NULL COMMENT '允许管理的院区编码',
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_admin_hospital ON sys_admin_hospital (admin_user_id, hospital_code);

-- ---------------- 家庭成员 / 代管档案 ----------------
CREATE TABLE IF NOT EXISTS family_member (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  owner_user_id  BIGINT        NOT NULL,
  name           VARCHAR(64)   NOT NULL,
  relation       VARCHAR(20),
  birth_year     INT,
  gender         VARCHAR(10),
  allergy_json   VARCHAR(2000) NOT NULL DEFAULT '[]',
  chronic_json   VARCHAR(2000) NOT NULL DEFAULT '[]',
  medication_json VARCHAR(2000) NOT NULL DEFAULT '[]',
  created_at     TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted        TINYINT       NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_family_owner ON family_member (owner_user_id);

-- ---------------- 患者自测指标 ----------------
CREATE TABLE IF NOT EXISTS self_metric (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT       NOT NULL,
  member_id   BIGINT                COMMENT 'NULL=本人；非空=家庭成员 id',
  metric_type VARCHAR(20)  NOT NULL COMMENT 'BP / GLUCOSE / WEIGHT / TEMP',
  value1      DOUBLE       NOT NULL COMMENT 'BP=收缩压, GLUCOSE=值, WEIGHT=kg, TEMP=℃',
  value2      DOUBLE                COMMENT 'BP=舒张压',
  unit        VARCHAR(20),
  measured_at DATE         NOT NULL,
  note        VARCHAR(200),
  created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted     TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_self_metric_user ON self_metric (user_id, member_id, measured_at);

-- ---------------- 用药计划 ----------------
CREATE TABLE IF NOT EXISTS medication_plan (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT       NOT NULL,
  member_id  BIGINT                COMMENT 'NULL=本人；非空=家庭成员 id',
  drug_name  VARCHAR(128) NOT NULL,
  dose       VARCHAR(64),
  times      VARCHAR(200) NOT NULL COMMENT 'HH:mm 逗号分隔',
  start_date DATE,
  end_date   DATE,
  enabled    TINYINT      NOT NULL DEFAULT 1,
  created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted    TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_med_plan_user ON medication_plan (user_id, enabled);

-- ---------------- 医患随访 ----------------
CREATE TABLE IF NOT EXISTS follow_up_plan (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  doctor_user_id  BIGINT       NOT NULL,
  patient_user_id BIGINT       NOT NULL,
  title           VARCHAR(200) NOT NULL,
  content         VARCHAR(2000),
  due_date        DATE,
  status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / DONE / CANCELLED',
  created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted         TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_followup_doctor_patient ON follow_up_plan (doctor_user_id, patient_user_id);
CREATE INDEX IF NOT EXISTS idx_followup_patient ON follow_up_plan (patient_user_id, status);

CREATE TABLE IF NOT EXISTS care_message (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  sender_user_id   BIGINT       NOT NULL,
  receiver_user_id BIGINT       NOT NULL,
  content          VARCHAR(2000) NOT NULL,
  read_at          TIMESTAMP,
  created_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted          TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_care_msg_pair ON care_message (sender_user_id, receiver_user_id, created_at);
CREATE INDEX IF NOT EXISTS idx_care_msg_receiver ON care_message (receiver_user_id, read_at);

CREATE TABLE IF NOT EXISTS follow_up_feedback (
  id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
  plan_id              BIGINT       NOT NULL,
  patient_user_id      BIGINT       NOT NULL,
  doctor_user_id       BIGINT       NOT NULL,
  member_id            BIGINT                COMMENT 'NULL=本人；非空=家庭成员 id',
  symptom_change       VARCHAR(20)  NOT NULL COMMENT 'BETTER / SAME / WORSE',
  symptom_note         VARCHAR(1000),
  medication_adherence VARCHAR(20)  COMMENT 'REGULAR / OCCASIONAL_MISSED / NOT_TAKING / NO_MEDICATION',
  medication_note      VARCHAR(500),
  rechecked            TINYINT      NOT NULL DEFAULT 0,
  rechecked_date       DATE,
  metric_snapshot      VARCHAR(1000)         COMMENT '提交时最近自测指标快照',
  note                 VARCHAR(1000),
  created_at           TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted              TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_followup_feedback_plan ON follow_up_feedback (plan_id, created_at);
CREATE INDEX IF NOT EXISTS idx_followup_feedback_doctor ON follow_up_feedback (doctor_user_id, patient_user_id, created_at);

-- ---------------- 院方队列 / 叫号最近快照 ----------------
CREATE TABLE IF NOT EXISTS booking_queue_state (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  external_order_no VARCHAR(64)  NOT NULL,
  hospital_code     VARCHAR(32)  NOT NULL,
  department        VARCHAR(64),
  queue_no          VARCHAR(32),
  pickup_code       VARCHAR(32),
  state             VARCHAR(20)  NOT NULL DEFAULT 'WAITING',
  current_called_no VARCHAR(32),
  ahead_count       INT,
  wait_minutes      INT,
  room              VARCHAR(128),
  source            VARCHAR(16)  NOT NULL DEFAULT 'HIS',
  reported_at       TIMESTAMP,
  created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_queue_state_order ON booking_queue_state (hospital_code, external_order_no);

-- ============================================================
-- 既有表补列（幂等）
-- ============================================================
ALTER TABLE medical_record ADD COLUMN IF NOT EXISTS member_id BIGINT NULL;
ALTER TABLE booking_order ADD COLUMN IF NOT EXISTS member_id BIGINT NULL;
ALTER TABLE booking_order ADD COLUMN IF NOT EXISTS version INT NOT NULL DEFAULT 0;
ALTER TABLE booking_order ADD COLUMN IF NOT EXISTS doctor_schedule_id BIGINT NULL;
ALTER TABLE reminder_task ADD COLUMN IF NOT EXISTS member_id BIGINT NULL;
ALTER TABLE access_audit ADD COLUMN IF NOT EXISTS doctor_id BIGINT NULL;
ALTER TABLE sys_notice ADD COLUMN IF NOT EXISTS hospital_code VARCHAR(32) NULL;
CREATE INDEX IF NOT EXISTS idx_notice_hospital ON sys_notice (hospital_code, status, published_at);
ALTER TABLE doctor_brief_token ADD COLUMN IF NOT EXISTS member_id BIGINT NULL;
ALTER TABLE doctor_brief_token ADD COLUMN IF NOT EXISTS booking_id BIGINT NULL;
ALTER TABLE doctor_brief_token ADD COLUMN IF NOT EXISTS issued_ip VARCHAR(64);
ALTER TABLE doctor_brief_token ADD COLUMN IF NOT EXISTS revoked_at TIMESTAMP NULL;
