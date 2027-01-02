-- ============================================================
-- 智诊通 · 业务库 schema（MySQL 8 专用）
-- 依据：docs/09-数据模型.md 与 H2 schema*.sql
--
-- 三条硬约束与 schema.sql 完全一致（这是产品级约束，与数据库无关）：
--   ① 原文不进库：medical_record.ocr_text / chat_message.content 是脱敏后文本
--   ② 逻辑删除统一用 deleted
--   ③ 跨院一律用 hospital_code，不建外键
-- ============================================================

SET NAMES utf8mb4;

DROP TABLE IF EXISTS follow_up_feedback;
DROP TABLE IF EXISTS follow_up_plan;
DROP TABLE IF EXISTS care_message;
DROP TABLE IF EXISTS medication_plan;
DROP TABLE IF EXISTS self_metric;
DROP TABLE IF EXISTS family_member;
DROP TABLE IF EXISTS sys_admin_hospital;
DROP TABLE IF EXISTS booking_queue_state;
DROP TABLE IF EXISTS doctor_brief_token;
DROP TABLE IF EXISTS knowledge_doc;
DROP TABLE IF EXISTS visit_step_progress;
DROP TABLE IF EXISTS chat_message;
DROP TABLE IF EXISTS access_audit;
DROP TABLE IF EXISTS access_preference;
DROP TABLE IF EXISTS patient_binding;
DROP TABLE IF EXISTS his_push_batch;
DROP TABLE IF EXISTS hospital_credential;
DROP TABLE IF EXISTS sys_notice;
DROP TABLE IF EXISTS hospital_place;
DROP TABLE IF EXISTS reminder_task;
DROP TABLE IF EXISTS booking_order;
DROP TABLE IF EXISTS medical_record;
DROP TABLE IF EXISTS patient_profile;
DROP TABLE IF EXISTS hospital;
DROP TABLE IF EXISTS sys_user;

-- ---------------- 1. 用户 ----------------
CREATE TABLE sys_user (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(64)  NOT NULL COMMENT '登录名，手机号即登录名',
  display_name  VARCHAR(64)           COMMENT '展示名（注册填的姓名），不做身份核验',
  password_hash VARCHAR(100) NOT NULL COMMENT 'bcrypt，绝不明文',
  recovery_hash VARCHAR(100)          COMMENT '恢复码，也是 bcrypt',
  role          VARCHAR(20)  NOT NULL DEFAULT 'PATIENT',
  enabled       TINYINT(1)   NOT NULL DEFAULT 1,
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)   NOT NULL DEFAULT 0,
  UNIQUE KEY uk_user_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='认证主体。手机号即登录名；不收身份证、不做真实身份核验';

-- ---------------- 2. 院区 ----------------
CREATE TABLE hospital (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32)  NOT NULL COMMENT '对外标识，跨表引用只用它',
  name          VARCHAR(128) NOT NULL,
  level         VARCHAR(32)           COMMENT '三甲 / 二甲',
  city          VARCHAR(64),
  adapter_type  VARCHAR(32)  NOT NULL DEFAULT 'MOCK' COMMENT 'MOCK / HL7 / FHIR',
  enabled       TINYINT(1)   NOT NULL DEFAULT 1,
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)   NOT NULL DEFAULT 0,
  UNIQUE KEY uk_hospital_code (hospital_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='院区。外部系统，不建外键';

-- ---------------- 3. 患者档案 ----------------
CREATE TABLE patient_profile (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id         BIGINT        NOT NULL,
  birth_year      INT                    COMMENT '只存年份',
  gender          VARCHAR(10),
  allergy_json    VARCHAR(2000) NOT NULL DEFAULT '[]',
  chronic_json    VARCHAR(2000) NOT NULL DEFAULT '[]',
  medication_json VARCHAR(2000) NOT NULL DEFAULT '[]',
  created_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         TINYINT(1)    NOT NULL DEFAULT 0,
  UNIQUE KEY uk_profile_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='患者档案。过敏与慢病用 JSON，永远整份读写';

-- ---------------- 4. 就诊记录 ----------------
CREATE TABLE medical_record (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id         BIGINT       NOT NULL,
  member_id       BIGINT                COMMENT 'NULL=本人；非空=家庭成员 id',
  hospital_code   VARCHAR(32)  NOT NULL COMMENT '跨院标识，非外键',
  visit_date      DATE         NOT NULL,
  department      VARCHAR(64),
  diagnosis_brief VARCHAR(500)          COMMENT '脱敏后的诊断摘要',
  ocr_text        TEXT                  COMMENT '脱敏后文本；原文不落库',
  file_name       VARCHAR(255),
  file_size       BIGINT,
  source          VARCHAR(20)  NOT NULL DEFAULT 'UPLOAD' COMMENT 'UPLOAD / MANUAL',
  created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_record_user_date (user_id, visit_date),
  KEY idx_record_user_hospital (user_id, hospital_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='就诊记录。ocr_text 是脱敏后的，不是原文';

-- ---------------- 5. 预约单 ----------------
CREATE TABLE booking_order (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id           BIGINT       NOT NULL,
  member_id         BIGINT                COMMENT 'NULL=本人；非空=家庭成员 id',
  hospital_code     VARCHAR(32)  NOT NULL,
  department        VARCHAR(64)  NOT NULL,
  visit_time        DATETIME     NOT NULL,
  status            VARCHAR(20)  NOT NULL DEFAULT 'CREATED'
                    COMMENT 'CREATED -> CONFIRMED -> COMPLETED，任一状态可 -> CANCELLED',
  external_order_no VARCHAR(64)           COMMENT '对方系统单号，Mock 阶段为空',
  remark            VARCHAR(500),
  doctor_id         BIGINT                COMMENT '排班医生 id；为空表示按科室挂号',
  doctor_name       VARCHAR(64)           COMMENT '医生姓名快照',
  doctor_schedule_id BIGINT               COMMENT '实际占用的医生排班 id',
  checkin_at        DATETIME              COMMENT '本地签到时间；不代表院方侧已报到',
  version           INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted           TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_booking_user (user_id, visit_time),
  KEY idx_booking_status (status, visit_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='预约单。状态迁移由 Service 校验，不依赖数据库约束';

-- ---------------- 6. 提醒任务 ----------------
CREATE TABLE reminder_task (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT       NOT NULL,
  member_id   BIGINT                COMMENT 'NULL=本人；非空=家庭成员 id',
  ref_type    VARCHAR(20)  NOT NULL COMMENT 'BOOKING / RECORD / PLAN',
  ref_id      BIGINT                COMMENT '可能为空，表示不挂具体单据',
  title       VARCHAR(200) NOT NULL,
  detail      VARCHAR(1000),
  reason      VARCHAR(500)          COMMENT '为什么提醒（可解释性）',
  dedupe_key  VARCHAR(200),
  due_at      DATETIME     NOT NULL,
  status      VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  sent_at     TIMESTAMP    NULL,
  created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_reminder_due (status, due_at),
  KEY idx_reminder_user (user_id, due_at),
  UNIQUE KEY uk_reminder_dedupe (user_id, dedupe_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='提醒任务。reason 字段是这张表的灵魂';

-- ---------------- 7. 院内地点与服务点 ----------------
CREATE TABLE hospital_place (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32)  NOT NULL COMMENT '院区标识',
  place_type    VARCHAR(20)  NOT NULL COMMENT 'REGISTER/LAB/CLINIC/EXAM/PHARMACY/CASHIER/REPORT/OTHER',
  department    VARCHAR(64)           COMMENT '为 NULL 表示与科室无关',
  name          VARCHAR(128) NOT NULL,
  building      VARCHAR(64),
  floor         VARCHAR(20),
  directions    VARCHAR(500)          COMMENT '口语化指引，不是坐标',
  open_hours    VARCHAR(200),
  est_minutes   INT                   COMMENT '处理时长（分钟）',
  sort_order    INT          NOT NULL DEFAULT 100,
  data_quality  VARCHAR(20)  NOT NULL DEFAULT 'SAMPLE' COMMENT 'REAL 院方提供 / SAMPLE 示意',
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_place_lookup (hospital_code, place_type, department)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='院内地点。data_quality 区分院方真实数据与演示示意数据';

-- ---------------- 8. 系统公告 ----------------
CREATE TABLE sys_notice (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  title         VARCHAR(200) NOT NULL,
  hospital_code VARCHAR(32)           COMMENT 'NULL=全院公告；非空=仅该院区患者可见',
  content       TEXT         NOT NULL COMMENT '正文，课设阶段按纯文本渲染',
  level         VARCHAR(20)  NOT NULL DEFAULT 'INFO' COMMENT 'INFO 通知 / WARN 提醒 / URGENT 紧急',
  pinned        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '置顶；排序优先于发布时间',
  status        VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' COMMENT 'PUBLISHED / DRAFT',
  published_at  DATETIME              COMMENT 'null 表示尚未发布',
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_notice_published (status, published_at),
  KEY idx_notice_hospital (hospital_code, status, published_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='系统公告。草稿只对管理端可见';

-- ---------------- 9. 院方接入凭据 ----------------
CREATE TABLE hospital_credential (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32)  NOT NULL,
  app_key       VARCHAR(64)  NOT NULL,
  app_secret    VARCHAR(128) NOT NULL,
  label         VARCHAR(64),
  contact       VARCHAR(128),
  enabled       TINYINT(1)   NOT NULL DEFAULT 1,
  last_used_at  TIMESTAMP    NULL,
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)   NOT NULL DEFAULT 0,
  UNIQUE KEY uk_credential_appkey (app_key),
  KEY idx_credential_hospital (hospital_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='院方接入凭据';

-- ---------------- 10. 院方推送幂等记录 ----------------
CREATE TABLE his_push_batch (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32)  NOT NULL,
  batch_id      VARCHAR(128) NOT NULL,
  push_type     VARCHAR(20)  NOT NULL DEFAULT 'PLACES',
  item_count    INT          NOT NULL DEFAULT 0,
  applied_count INT          NOT NULL DEFAULT 0,
  result        VARCHAR(20)  NOT NULL DEFAULT 'APPLIED',
  message       VARCHAR(500),
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_push_batch (hospital_code, batch_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='院方推送的幂等记录';

-- ---------------- 11. 患者与院方绑定关系 ----------------
CREATE TABLE patient_binding (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id       BIGINT      NOT NULL COMMENT '我方患者ID',
  hospital_code VARCHAR(32) NOT NULL COMMENT '绑定到哪个院区',
  match_code    VARCHAR(32) NOT NULL COMMENT '院方调阅时携带的匹配码',
  enabled       TINYINT(1)  NOT NULL DEFAULT 1,
  created_at    TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)  NOT NULL DEFAULT 0,
  UNIQUE KEY uk_binding_code (match_code),
  KEY idx_binding_hospital (hospital_code, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='患者与院方绑定关系';

-- ---------------- 12. 调阅授权偏好 ----------------
CREATE TABLE access_preference (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT     NOT NULL,
  auto_grant  TINYINT(1) NOT NULL DEFAULT 1,
  created_at  TIMESTAMP  NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  TIMESTAMP  NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_access_pref_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='患者自动授权调阅偏好';

-- ---------------- 13. 调阅审计日志 ----------------
CREATE TABLE access_audit (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id       BIGINT      NOT NULL COMMENT '被查阅的患者',
  doctor_id     BIGINT               COMMENT '查阅医生用户 ID；匿名摘要为 NULL',
  hospital_code VARCHAR(32) NOT NULL COMMENT '哪个院区来查的',
  app_key       VARCHAR(64) NOT NULL COMMENT '哪套凭据',
  action        VARCHAR(32) NOT NULL COMMENT 'VIEW_REPORT_LIST / VIEW_REPORT_DETAIL / ARCHIVED',
  visit_date    DATE,
  record_ids    VARCHAR(1000),
  item_count    INT         NOT NULL DEFAULT 0,
  archived      TINYINT(1)  NOT NULL DEFAULT 0,
  client_ip     VARCHAR(64),
  created_at    TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_audit_user_time (user_id, created_at DESC),
  KEY idx_audit_hospital_time (hospital_code, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='院方调阅审计日志';

-- ---------------- 14. 问诊对话留痕 ----------------
CREATE TABLE chat_message (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT      NOT NULL COMMENT '归属患者；查询必须带，防越权',
  session_id  VARCHAR(64) NOT NULL COMMENT '前端生成的会话标识，同一用户内区分多次对话',
  turn_id     VARCHAR(64),
  role        VARCHAR(16) NOT NULL COMMENT 'user / assistant',
  content     TEXT        NOT NULL COMMENT '脱敏后的文本；原文不落库',
  created_at  DATETIME    NULL     COMMENT 'MyBatis-Plus 自动填充（MetaTimeHandler）',
  deleted     TINYINT(1)  NOT NULL DEFAULT 0,
  KEY idx_chat_user_session (user_id, session_id, created_at),
  KEY idx_chat_user_time (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='问诊对话留痕';

-- ---------------- 15. 就诊流程进度 ----------------
CREATE TABLE visit_step_progress (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT      NOT NULL COMMENT '归属患者；查询必须带，防越权',
  booking_id  BIGINT      NOT NULL COMMENT '哪一张预约单的进度',
  nav_key     VARCHAR(96) NOT NULL COMMENT '阶段编码或 阶段:科室',
  state       VARCHAR(16) NOT NULL COMMENT 'DONE / SKIPPED',
  done_at     TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     TINYINT(1)  NOT NULL DEFAULT 0,
  UNIQUE KEY uk_visit_step (user_id, booking_id, nav_key),
  KEY idx_visit_step_booking (booking_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='就诊流程进度';

-- ---------------- 16. 院方知识库文档 ----------------
CREATE TABLE knowledge_doc (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  title          VARCHAR(200) NOT NULL,
  doc_type       VARCHAR(40)  NOT NULL DEFAULT 'NOTICE' COMMENT 'NOTICE / DEPARTMENT_INTRO / EXAM_GUIDE / MEDICATION_GUIDE',
  hospital_code  VARCHAR(32)           COMMENT '院区编码，为空表示全院通用',
  department     VARCHAR(64)           COMMENT '科室名称，为空表示不限定科室',
  content        TEXT         NOT NULL,
  status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / DRAFT / EXPIRED',
  effective_from DATE,
  expire_at      DATE,
  chunk_count    INT          NOT NULL DEFAULT 1,
  indexed_at     TIMESTAMP    NULL,
  created_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted        TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_kb_scope (status, hospital_code, department),
  KEY idx_kb_type (doc_type, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='院方知识库文档';

-- ---------------- 17. 医生端一次性看诊摘要分享令牌 ----------------
CREATE TABLE doctor_brief_token (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT      NOT NULL,
  member_id  BIGINT               COMMENT '摘要所属家庭成员 id（NULL=本人）',
  booking_id BIGINT               COMMENT '关联预约单 id（可选）',
  issued_ip  VARCHAR(64)          COMMENT '签发时客户端 IP',
  token_hash VARCHAR(64) NOT NULL,
  expires_at TIMESTAMP   NOT NULL,
  used_at    TIMESTAMP   NULL,
  revoked    TINYINT(1)  NOT NULL DEFAULT 0,
  revoked_at TIMESTAMP   NULL,
  viewer_ip  VARCHAR(64),
  created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted    TINYINT(1)  NOT NULL DEFAULT 0,
  UNIQUE KEY uk_brief_token_hash (token_hash),
  KEY idx_brief_token_user (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='医生端一次性看诊摘要分享令牌';

-- ---------------- 18. 科室 ----------------
DROP TABLE IF EXISTS department;
CREATE TABLE department (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32)  NOT NULL,
  name          VARCHAR(64)  NOT NULL,
  description   VARCHAR(500),
  location      VARCHAR(128),
  sort_order    INT          NOT NULL DEFAULT 0,
  enabled       TINYINT(1)   NOT NULL DEFAULT 1,
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_department_hospital (hospital_code, name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='科室信息';

-- ---------------- 19. 医生资料 ----------------
DROP TABLE IF EXISTS doctor;
CREATE TABLE doctor (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id       BIGINT,
  hospital_code VARCHAR(32)  NOT NULL,
  department_id BIGINT       NOT NULL,
  name          VARCHAR(64)  NOT NULL,
  title         VARCHAR(64),
  specialty     VARCHAR(500),
  intro         VARCHAR(1000),
  enabled       TINYINT(1)   NOT NULL DEFAULT 1,
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_doctor_dept (hospital_code, department_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='医生资料';

-- ---------------- 20. 医生排班 ----------------
DROP TABLE IF EXISTS doctor_schedule;
CREATE TABLE doctor_schedule (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  doctor_id       BIGINT      NOT NULL,
  work_date       DATE        NOT NULL,
  period          VARCHAR(10) NOT NULL DEFAULT 'AM',
  total_slots     INT         NOT NULL DEFAULT 3,
  remaining_slots INT         NOT NULL DEFAULT 3,
  enabled         TINYINT(1)  NOT NULL DEFAULT 1,
  created_at      TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         TINYINT(1)  NOT NULL DEFAULT 0,
  KEY idx_schedule_doctor_date (doctor_id, work_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='医生排班号源';

-- ---------------- 21. 就医评价 ----------------
DROP TABLE IF EXISTS visit_evaluation;
CREATE TABLE visit_evaluation (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  booking_id    BIGINT        NOT NULL,
  user_id       BIGINT        NOT NULL,
  doctor_id     BIGINT,
  hospital_code VARCHAR(32),
  department    VARCHAR(64),
  rating        INT           NOT NULL,
  content       VARCHAR(1000),
  created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)    NOT NULL DEFAULT 0,
  KEY idx_eval_booking (booking_id),
  KEY idx_eval_doctor (doctor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='患者就医评价';

-- ---------------- 22. 在线咨询 ----------------
DROP TABLE IF EXISTS consultation_message;
DROP TABLE IF EXISTS consultation;
CREATE TABLE consultation (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT        NOT NULL,
  doctor_id  BIGINT        NOT NULL,
  title      VARCHAR(200)  NOT NULL,
  symptom    VARCHAR(1000),
  status     VARCHAR(20)   NOT NULL DEFAULT 'OPEN',
  created_at TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted    TINYINT(1)    NOT NULL DEFAULT 0,
  KEY idx_consult_patient (user_id, created_at),
  KEY idx_consult_doctor (doctor_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='在线咨询会话';

CREATE TABLE consultation_message (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  consultation_id BIGINT        NOT NULL,
  sender_id       BIGINT        NOT NULL,
  sender_role     VARCHAR(20)   NOT NULL,
  content         VARCHAR(2000) NOT NULL,
  created_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted         TINYINT(1)    NOT NULL DEFAULT 0,
  KEY idx_consult_msg (consultation_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='在线咨询消息';

-- ---------------- 23. 系统角色与权限 ----------------
DROP TABLE IF EXISTS sys_role;
CREATE TABLE sys_role (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  code        VARCHAR(32)   NOT NULL,
  name        VARCHAR(64)   NOT NULL,
  description VARCHAR(500),
  permissions VARCHAR(1000),
  enabled     TINYINT(1)    NOT NULL DEFAULT 1,
  created_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     TINYINT(1)    NOT NULL DEFAULT 0,
  UNIQUE KEY uk_role_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='角色与权限配置';

-- ---------------- 24. 药品数据 ----------------
DROP TABLE IF EXISTS medicine;
CREATE TABLE medicine (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32),
  name          VARCHAR(128)  NOT NULL,
  category      VARCHAR(64),
  spec          VARCHAR(128),
  stock         INT           NOT NULL DEFAULT 0,
  price         DECIMAL(10,2) NOT NULL DEFAULT 0,
  usage_count   INT           NOT NULL DEFAULT 0,
  enabled       TINYINT(1)    NOT NULL DEFAULT 1,
  created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)    NOT NULL DEFAULT 0,
  KEY idx_medicine_hospital (hospital_code, category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='药品库存与使用统计';

-- ---------------- 25. 医院周报 ----------------
DROP TABLE IF EXISTS weekly_report;
CREATE TABLE weekly_report (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32),
  title         VARCHAR(200) NOT NULL,
  week_start    DATE         NOT NULL,
  week_end      DATE         NOT NULL,
  content       TEXT         NOT NULL,
  submitter     VARCHAR(64),
  status        VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_weekly_hospital (hospital_code, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='医院周报';

-- ---------------- 26. 院内资源共享 ----------------
DROP TABLE IF EXISTS shared_resource;
CREATE TABLE shared_resource (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32),
  title         VARCHAR(200)  NOT NULL,
  resource_type VARCHAR(32)   NOT NULL DEFAULT 'GUIDE',
  description   VARCHAR(1000),
  url           VARCHAR(500),
  enabled       TINYINT(1)    NOT NULL DEFAULT 1,
  created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT(1)    NOT NULL DEFAULT 0,
  KEY idx_resource_hospital (hospital_code, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='院内资源共享';

-- ---------------- 27. 院内聊天室消息 ----------------
DROP TABLE IF EXISTS chat_room_message;
CREATE TABLE chat_room_message (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32)   NOT NULL,
  sender_id     BIGINT        NOT NULL,
  sender_name   VARCHAR(64),
  sender_role   VARCHAR(20),
  content       VARCHAR(1000) NOT NULL,
  created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT(1)    NOT NULL DEFAULT 0,
  KEY idx_chatroom_hospital (hospital_code, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='院内聊天室消息';

-- ---------------- 28. 导诊规则配置 ----------------
DROP TABLE IF EXISTS guidance_rule;
CREATE TABLE guidance_rule (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  rule_type   VARCHAR(20)   NOT NULL COMMENT 'RED_FLAG / DEPARTMENT / SAFETY',
  code        VARCHAR(64)   NOT NULL COMMENT '规则编码',
  name        VARCHAR(128)  NOT NULL COMMENT '规则名称',
  pattern     TEXT          NOT NULL COMMENT '换行分隔的 Java 正则表达式',
  departments VARCHAR(500)  COMMENT '科室规则：推荐科室，逗号分隔',
  action      VARCHAR(20)   COMMENT '安全规则：rewritten/blocked/removed/flagged',
  replacement VARCHAR(1000) COMMENT '安全规则：改写后的文案',
  content     VARCHAR(2000) COMMENT '红线指引 / 科室理由 / 安全规则说明',
  enabled     TINYINT(1)    NOT NULL DEFAULT 1,
  sort_order  INT           NOT NULL DEFAULT 0,
  created_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     TINYINT(1)    NOT NULL DEFAULT 0,
  KEY idx_guidance_rule_type (rule_type, enabled, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='导诊规则配置';

-- ============================================================
-- 29-37. 功能回补新增表（对应 schema-backport.sql）
-- ============================================================

-- ---------------- 29. 管理员院区范围 ----------------
CREATE TABLE sys_admin_hospital (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  admin_user_id BIGINT       NOT NULL COMMENT '管理员 user_id',
  hospital_code VARCHAR(32)  NOT NULL COMMENT '允许管理的院区编码',
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_admin_hospital (admin_user_id, hospital_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='管理员与院区的范围绑定';

-- ---------------- 30. 家庭成员 / 代管档案 ----------------
CREATE TABLE family_member (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  owner_user_id    BIGINT       NOT NULL,
  name             VARCHAR(64)  NOT NULL,
  relation         VARCHAR(20),
  birth_year       INT,
  gender           VARCHAR(10),
  allergy_json     VARCHAR(2000) NOT NULL DEFAULT '[]',
  chronic_json     VARCHAR(2000) NOT NULL DEFAULT '[]',
  medication_json  VARCHAR(2000) NOT NULL DEFAULT '[]',
  created_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted          TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_family_owner (owner_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='家庭成员 / 代管档案';

-- ---------------- 31. 患者自测指标 ----------------
CREATE TABLE self_metric (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT       NOT NULL,
  member_id   BIGINT                COMMENT 'NULL=本人；非空=家庭成员 id',
  metric_type VARCHAR(20)  NOT NULL COMMENT 'BP / GLUCOSE / WEIGHT / TEMP',
  value1      DOUBLE       NOT NULL,
  value2      DOUBLE,
  unit        VARCHAR(20),
  measured_at DATE         NOT NULL,
  note        VARCHAR(200),
  created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted     TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_self_metric_user (user_id, member_id, measured_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='患者自测指标（血压/血糖/体重/体温）';

-- ---------------- 32. 用药计划 ----------------
CREATE TABLE medication_plan (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT       NOT NULL,
  member_id  BIGINT                COMMENT 'NULL=本人；非空=家庭成员 id',
  drug_name  VARCHAR(128) NOT NULL,
  dose       VARCHAR(64),
  times      VARCHAR(200) NOT NULL COMMENT 'HH:mm 逗号分隔',
  start_date DATE,
  end_date   DATE,
  enabled    TINYINT(1)   NOT NULL DEFAULT 1,
  created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted    TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_med_plan_user (user_id, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='患者用药计划（每日服药提醒）';

-- ---------------- 33. 医患随访计划 ----------------
CREATE TABLE follow_up_plan (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  doctor_user_id  BIGINT       NOT NULL,
  patient_user_id BIGINT       NOT NULL,
  title           VARCHAR(200) NOT NULL,
  content         VARCHAR(2000),
  due_date        DATE,
  status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
  created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_followup_doctor_patient (doctor_user_id, patient_user_id),
  KEY idx_followup_patient (patient_user_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='医生随访计划';

-- ---------------- 34. 医患消息 ----------------
CREATE TABLE care_message (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  sender_user_id   BIGINT        NOT NULL,
  receiver_user_id BIGINT        NOT NULL,
  content          VARCHAR(2000) NOT NULL,
  read_at          TIMESTAMP,
  created_at       TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted          TINYINT(1)    NOT NULL DEFAULT 0,
  KEY idx_care_msg_pair (sender_user_id, receiver_user_id, created_at),
  KEY idx_care_msg_receiver (receiver_user_id, read_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='医患消息';

-- ---------------- 35. 随访反馈 ----------------
CREATE TABLE follow_up_feedback (
  id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
  plan_id              BIGINT       NOT NULL,
  patient_user_id      BIGINT       NOT NULL,
  doctor_user_id       BIGINT       NOT NULL,
  member_id            BIGINT,
  symptom_change       VARCHAR(20)  NOT NULL COMMENT 'BETTER / SAME / WORSE',
  symptom_note         VARCHAR(1000),
  medication_adherence VARCHAR(20),
  medication_note      VARCHAR(500),
  rechecked            TINYINT(1)   NOT NULL DEFAULT 0,
  rechecked_date       DATE,
  metric_snapshot      VARCHAR(1000),
  note                 VARCHAR(1000),
  created_at           TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted              TINYINT(1)   NOT NULL DEFAULT 0,
  KEY idx_followup_feedback_plan (plan_id, created_at),
  KEY idx_followup_feedback_doctor (doctor_user_id, patient_user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='随访反馈';

-- ---------------- 36. 院方队列/叫号最近快照 ----------------
CREATE TABLE booking_queue_state (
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
  updated_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_queue_state_order (hospital_code, external_order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='院方队列/叫号最近快照（Pull/Push 写入）';

-- ---------------- 37. 预留：无新增表（doctor_brief_token 扩展已在上方） ----------------
