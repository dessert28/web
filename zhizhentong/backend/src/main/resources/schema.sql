-- ============================================================
-- 智诊通 · 业务库 schema（H2 语法，兼容 MySQL）
-- 依据：docs/09-数据模型.md
--
-- 三条硬约束（必须守住，答辩会被问）：
--   ① **原文不进 MySQL**。患者上传的病历原文只存在浏览器 IndexedDB。
--      这里的 medical_record 存的是"脱敏后的摘要 + 文件元信息"，
--      没有任何可以直接还原原图的字段。
--   ② 逻辑删除统一用 deleted 字段（MyBatis-Plus global-config 配好）。
--   ③ 跨院数据一律用 hospital_code 而不是外键 —— 院区是外部系统，
--      它的主键不归我们管，用外键会在对方换系统时把我们的库锁死。
-- ============================================================

DROP TABLE IF EXISTS sys_notice;
DROP TABLE IF EXISTS reminder_task;
DROP TABLE IF EXISTS booking_order;
DROP TABLE IF EXISTS medical_record;
DROP TABLE IF EXISTS patient_profile;
DROP TABLE IF EXISTS hospital;
DROP TABLE IF EXISTS sys_user;

-- ---------------- 用户 ----------------
-- 为什么单独一张 sys_user 而不是塞进 patient_profile：
--   认证与业务档案是两件事。密码要能改、能被禁用，
--   业务档案不会因为这个人的密码泄露而需要重建。
CREATE TABLE sys_user (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(64)  NOT NULL COMMENT '登录名，手机号即登录名',
  display_name  VARCHAR(64)           COMMENT '展示名（注册填的姓名），不做身份核验',
  password_hash VARCHAR(100) NOT NULL COMMENT 'bcrypt，绝不明文',
  recovery_hash VARCHAR(100)          COMMENT '恢复码，也是 bcrypt',
  role          VARCHAR(20)  NOT NULL DEFAULT 'PATIENT',
  enabled       TINYINT      NOT NULL DEFAULT 1,
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uk_user_username ON sys_user (username);

-- ---------------- 院区 ----------------
-- hospital_code 是对外唯一标识（如 "MOCK-A"），跨表引用只用它。
CREATE TABLE hospital (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32)  NOT NULL COMMENT '对外标识，跨表引用用这个',
  name          VARCHAR(128) NOT NULL,
  level         VARCHAR(32)           COMMENT '三甲 / 二甲',
  city          VARCHAR(64),
  -- 适配器类型：MOCK / HL7 / FHIR。省赛只有 MOCK
  adapter_type  VARCHAR(32)  NOT NULL DEFAULT 'MOCK',
  enabled       TINYINT      NOT NULL DEFAULT 1,
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uk_hospital_code ON hospital (hospital_code);

-- ---------------- 患者档案 ----------------
-- 刻意不存：真名 / 身份证 / 手机号 / 住址。
-- 这些留在浏览器；服务端只需要能区分"这是同一个人"。
CREATE TABLE patient_profile (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id       BIGINT       NOT NULL,
  birth_year    INT                   COMMENT '只存年份，精确到日没有业务价值',
  gender        VARCHAR(10),
  -- 过敏史与慢病用 JSON 存。为什么不用关联表：
  --   这两份数据永远是"整份读取、整份覆盖"，没有按项查询的需求，
  --   拆表只会带来 join 成本。docs/09 已论证过。
  allergy_json  VARCHAR(2000) NOT NULL DEFAULT '[]',
  chronic_json  VARCHAR(2000) NOT NULL DEFAULT '[]',
  -- 在用的药（跨院处方汇总）。为什么单独一列而不是并进 chronic_json：
  -- 用药冲突检测要按药名精确匹配，和慢病混在一起还得先拆
  medication_json VARCHAR(2000) NOT NULL DEFAULT '[]',
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uk_profile_user ON patient_profile (user_id);

-- ---------------- 就诊记录 ----------------
-- 注意 ocr_text 字段：存的是**脱敏后**的文本。
-- 原文（扫描件、照片）只在患者设备上，这里连存储字段都没有。
CREATE TABLE medical_record (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id         BIGINT       NOT NULL,
  hospital_code   VARCHAR(32)  NOT NULL COMMENT '跨院标识，非外键',
  visit_date      DATE         NOT NULL,
  department      VARCHAR(64),
  diagnosis_brief VARCHAR(500)          COMMENT '脱敏后的诊断摘要',
  ocr_text        TEXT                  COMMENT '脱敏后文本；原文不落库',
  file_name       VARCHAR(255)          COMMENT '文件名保留，用于展示"我上传过什么"',
  file_size       BIGINT,
  source          VARCHAR(20)  NOT NULL DEFAULT 'UPLOAD' COMMENT 'UPLOAD / MANUAL',
  created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted         TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX idx_record_user_date ON medical_record (user_id, visit_date);
CREATE INDEX idx_record_user_hospital ON medical_record (user_id, hospital_code);

-- ---------------- 预约单 ----------------
CREATE TABLE booking_order (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id         BIGINT       NOT NULL,
  hospital_code   VARCHAR(32)  NOT NULL,
  department      VARCHAR(64)  NOT NULL,
  visit_time      TIMESTAMP    NOT NULL,
  -- 状态机：CREATED -> CONFIRMED -> COMPLETED，任一状态可 -> CANCELLED
  status          VARCHAR(20)  NOT NULL DEFAULT 'CREATED',
  external_order_no VARCHAR(64)         COMMENT '对方系统的单号，Mock 阶段为空',
  remark          VARCHAR(500),
  -- 实习/排班医生：可选，不传表示按科室挂号（兼容原有链路）
  doctor_id       BIGINT,
  doctor_name     VARCHAR(64),
  -- 患者自助签到的时间。NULL 表示还没签到。
  -- 刻意不放进状态机：签到不改变"能不能取消"，只多一个时间点。
  checkin_at      TIMESTAMP             COMMENT '本地签到时间；不代表院方侧已报到',
  created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted         TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX idx_booking_user ON booking_order (user_id, visit_time);
CREATE INDEX idx_booking_status ON booking_order (status, visit_time);

-- ---------------- 提醒任务 ----------------
-- 这张表是"提醒引擎"的落点。可解释性体现在 reason 字段：
-- 每条提醒都要能说清楚"为什么提醒你"。
CREATE TABLE reminder_task (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id         BIGINT       NOT NULL,
  -- 关联对象：可以是 booking 也可以是 record，用类型区分
  ref_type        VARCHAR(20)  NOT NULL COMMENT 'BOOKING / RECORD / PLAN',
  ref_id          BIGINT                COMMENT '可能为空，表示不挂具体单据',
  title           VARCHAR(200) NOT NULL,
  detail          VARCHAR(1000),
  -- 为什么提醒（可解释性）：如"距就诊还有 24 小时，需空腹"
  reason          VARCHAR(500),
  -- 幂等键：由「规则名 | 关联类型 | 关联 id | 判别串」拼成，唯一索引兜底。
  -- 引擎每 5 分钟扫一次，同一份数据跑一万次也只能落一条，靠的就是这列。
  -- 不为空的旧数据/手工录入的提醒可以留空（NULL 不参与唯一约束）。
  dedupe_key      VARCHAR(200),
  due_at          TIMESTAMP    NOT NULL,
  -- 状态：PENDING -> SENT -> DONE / SKIPPED
  status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  sent_at         TIMESTAMP,
  created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted         TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX idx_reminder_due ON reminder_task (status, due_at);
CREATE INDEX idx_reminder_user ON reminder_task (user_id, due_at);
-- 唯一定的是「同一个用户 + 同一个幂等键」，不是全局唯一：
-- 两个患者各自有一条"明天禁食"是完全正常的
CREATE UNIQUE INDEX uk_reminder_dedupe ON reminder_task (user_id, dedupe_key);

-- ============================================================
-- 院内地点与服务点 —— 「在院内」那一段的导航数据
--
-- 为什么单独一张表而不是写死在代码里：
--   院内的楼层分布是**每家医院自己的事实**，换一家医院就得重录一遍。
--   写死在代码里意味着每接一家医院都要改代码、发版；
--   做成数据表，医院运营人员自己就能维护。
--
-- 用 IF NOT EXISTS：测试会创建多个 Spring 上下文
-- （MockMvc 与非 MockMvc 的配置不同），它们共用同一个 H2 内存库。
-- 不加这一句，第二个上下文执行建表语句时会因表已存在而启动失败 ——
-- 这是实测踩到的：单独跑测试类通过，一起跑就 26 个错误。
-- ============================================================
CREATE TABLE IF NOT EXISTS hospital_place (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32)  NOT NULL COMMENT '院区标识，与 hospital.hospital_code 对应',
  place_type    VARCHAR(20)  NOT NULL COMMENT 'REGISTER/LAB/CLINIC/EXAM/PHARMACY/CASHIER/REPORT/OTHER',
  department    VARCHAR(64)           COMMENT '为 NULL 表示与科室无关',
  name          VARCHAR(128) NOT NULL COMMENT '展示名，如"门诊三楼检验科抽血窗口"',
  building      VARCHAR(64)           COMMENT '楼栋，如"门诊楼"',
  floor         VARCHAR(20)           COMMENT '楼层，如"3F"',
  directions    VARCHAR(500)          COMMENT '口语化指引，不是坐标',
  open_hours    VARCHAR(200)          COMMENT '如"周一至周六 7:30-17:00"',
  est_minutes   INT                   COMMENT '处理时长（分钟）',
  sort_order    INT          NOT NULL DEFAULT 100,
  data_quality  VARCHAR(20)  NOT NULL DEFAULT 'SAMPLE' COMMENT 'REAL 院方提供 / SAMPLE 示意',
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_place_lookup ON hospital_place (hospital_code, place_type, department);

-- ============================================================
-- 系统公告
--
-- 为什么单独一张表而不是并进院方知识库：
--   公告是「院方主动让所有患者看到」的广播，知识库是「患者问什么答什么」
--   的检索语料。公告有置顶、有草稿、会过期，知识库文档是长期沉淀；
--   混在一起，公告的置顶与过期逻辑会污染检索结果。
--
-- 为什么 status 与 published_at 分开：
--   草稿没有发布时间；已发布的公告也可能撤回后再次发布。
--   用「publishedAt 是否为空」代替状态，撤稿就只能抹掉时间，
--   重新发布时历史发布时间就丢了。
--
-- 用 IF NOT EXISTS：与 hospital_place 同理，测试会创建多个 Spring 上下文，
-- 它们共用同一个 H2 内存库，第二次执行建表不能失败。
-- ============================================================
CREATE TABLE IF NOT EXISTS sys_notice (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  title         VARCHAR(200) NOT NULL,
  content       TEXT         NOT NULL COMMENT '正文，课设阶段按纯文本渲染',
  level         VARCHAR(20)  NOT NULL DEFAULT 'INFO' COMMENT 'INFO 通知 / WARN 提醒 / URGENT 紧急',
  pinned        TINYINT      NOT NULL DEFAULT 0 COMMENT '置顶；排序优先于发布时间',
  status        VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' COMMENT 'PUBLISHED / DRAFT，草稿只对管理端可见',
  -- 发布时间与创建时间分开：支持「提前写好、到点发布」，
  -- 患者端按 published_at <= now 过滤
  published_at  TIMESTAMP             COMMENT 'null 表示尚未发布',
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0
);
-- 患者端每次打开首页都要查「已发布且已到发布时间」的前几条，按这两列走索引
CREATE INDEX IF NOT EXISTS idx_notice_published ON sys_notice (status, published_at);

-- ============================================================
-- 院方知识库文档
-- ============================================================
CREATE TABLE IF NOT EXISTS knowledge_doc (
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
  updated_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted        TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_kb_scope ON knowledge_doc (status, hospital_code, department);
CREATE INDEX IF NOT EXISTS idx_kb_type ON knowledge_doc (doc_type, status);

-- ============================================================
-- 医生端一次性看诊摘要分享令牌
-- ============================================================
CREATE TABLE IF NOT EXISTS doctor_brief_token (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT      NOT NULL,
  token_hash VARCHAR(64) NOT NULL,
  expires_at TIMESTAMP   NOT NULL,
  used_at    TIMESTAMP   NULL,
  revoked    TINYINT     NOT NULL DEFAULT 0,
  revoked_at TIMESTAMP   NULL,
  viewer_ip  VARCHAR(64),
  created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted    TINYINT     NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_brief_token_hash ON doctor_brief_token (token_hash);
CREATE INDEX IF NOT EXISTS idx_brief_token_user ON doctor_brief_token (user_id, created_at);

-- ============================================================
-- 大作业补齐模块：组织目录 / 排班 / 评价 / 咨询 / 治理 / 公共服务
-- 说明：全部使用 IF NOT EXISTS，避免多个 Spring 上下文共用同一 H2 内存库时重复建表报错。
-- ============================================================

-- ---------------- 科室 ----------------
CREATE TABLE IF NOT EXISTS department (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32)  NOT NULL,
  name          VARCHAR(64)  NOT NULL,
  description   VARCHAR(500),
  location      VARCHAR(128),
  sort_order    INT          NOT NULL DEFAULT 0,
  enabled       TINYINT      NOT NULL DEFAULT 1,
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_department_hospital ON department (hospital_code, name);

-- ---------------- 医生资料 ----------------
CREATE TABLE IF NOT EXISTS doctor (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id       BIGINT,
  hospital_code VARCHAR(32)  NOT NULL,
  department_id BIGINT       NOT NULL,
  name          VARCHAR(64)  NOT NULL,
  title         VARCHAR(64),
  specialty     VARCHAR(500),
  intro         VARCHAR(1000),
  enabled       TINYINT      NOT NULL DEFAULT 1,
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_doctor_dept ON doctor (hospital_code, department_id);

-- ---------------- 医生排班 ----------------
CREATE TABLE IF NOT EXISTS doctor_schedule (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  doctor_id       BIGINT      NOT NULL,
  work_date       DATE        NOT NULL,
  period          VARCHAR(10) NOT NULL DEFAULT 'AM',
  total_slots     INT         NOT NULL DEFAULT 3,
  remaining_slots INT         NOT NULL DEFAULT 3,
  enabled         TINYINT     NOT NULL DEFAULT 1,
  created_at      TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted         TINYINT     NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_schedule_doctor_date ON doctor_schedule (doctor_id, work_date);

-- ---------------- 就医评价 ----------------
CREATE TABLE IF NOT EXISTS visit_evaluation (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  booking_id    BIGINT        NOT NULL,
  user_id       BIGINT        NOT NULL,
  doctor_id     BIGINT,
  hospital_code VARCHAR(32),
  department    VARCHAR(64),
  rating        INT           NOT NULL,
  content       VARCHAR(1000),
  created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT       NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_eval_booking ON visit_evaluation (booking_id);
CREATE INDEX IF NOT EXISTS idx_eval_doctor ON visit_evaluation (doctor_id);

-- ---------------- 在线咨询 ----------------
CREATE TABLE IF NOT EXISTS consultation (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT        NOT NULL,
  doctor_id  BIGINT        NOT NULL,
  title      VARCHAR(200)  NOT NULL,
  symptom    VARCHAR(1000),
  status     VARCHAR(20)   NOT NULL DEFAULT 'OPEN',
  created_at TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted    TINYINT       NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_consult_patient ON consultation (user_id, created_at);
CREATE INDEX IF NOT EXISTS idx_consult_doctor ON consultation (doctor_id, status);

CREATE TABLE IF NOT EXISTS consultation_message (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  consultation_id BIGINT        NOT NULL,
  sender_id       BIGINT        NOT NULL,
  sender_role     VARCHAR(20)   NOT NULL,
  content         VARCHAR(2000) NOT NULL,
  created_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted         TINYINT       NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_consult_msg ON consultation_message (consultation_id, id);

-- ---------------- 系统角色与权限 ----------------
CREATE TABLE IF NOT EXISTS sys_role (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  code        VARCHAR(32)   NOT NULL,
  name        VARCHAR(64)   NOT NULL,
  description VARCHAR(500),
  permissions VARCHAR(1000),
  enabled     TINYINT       NOT NULL DEFAULT 1,
  created_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted     TINYINT       NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_role_code ON sys_role (code);

-- ---------------- 药品数据（统计用） ----------------
CREATE TABLE IF NOT EXISTS medicine (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32),
  name          VARCHAR(128)  NOT NULL,
  category      VARCHAR(64),
  spec          VARCHAR(128),
  stock         INT           NOT NULL DEFAULT 0,
  price         DECIMAL(10,2) NOT NULL DEFAULT 0,
  usage_count   INT           NOT NULL DEFAULT 0,
  enabled       TINYINT       NOT NULL DEFAULT 1,
  created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT       NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_medicine_hospital ON medicine (hospital_code, category);

-- ---------------- 医院周报 ----------------
CREATE TABLE IF NOT EXISTS weekly_report (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32),
  title         VARCHAR(200) NOT NULL,
  week_start    DATE         NOT NULL,
  week_end      DATE         NOT NULL,
  content       TEXT         NOT NULL,
  submitter     VARCHAR(64),
  status        VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_weekly_hospital ON weekly_report (hospital_code, status);

-- ---------------- 院内资源共享 ----------------
CREATE TABLE IF NOT EXISTS shared_resource (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32),
  title         VARCHAR(200)  NOT NULL,
  resource_type VARCHAR(32)   NOT NULL DEFAULT 'GUIDE',
  description   VARCHAR(1000),
  url           VARCHAR(500),
  enabled       TINYINT       NOT NULL DEFAULT 1,
  created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT       NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_resource_hospital ON shared_resource (hospital_code, enabled);

-- ---------------- 院内聊天室消息 ----------------
CREATE TABLE IF NOT EXISTS chat_room_message (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_code VARCHAR(32)   NOT NULL,
  sender_id     BIGINT        NOT NULL,
  sender_name   VARCHAR(64),
  sender_role   VARCHAR(20),
  content       VARCHAR(1000) NOT NULL,
  created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT       NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_chatroom_hospital ON chat_room_message (hospital_code, id);

-- ============================================================
-- 导诊规则配置（管理端可维护：急症红线 / 分诊科室 / 安全审查）
-- pattern 为换行分隔的 Java 正则；运行时由 GuidanceRuleService 编译并热更新
-- ============================================================
CREATE TABLE IF NOT EXISTS guidance_rule (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  rule_type   VARCHAR(20)   NOT NULL,
  code        VARCHAR(64)   NOT NULL,
  name        VARCHAR(128)  NOT NULL,
  pattern     TEXT          NOT NULL,
  departments VARCHAR(500),
  action      VARCHAR(20),
  replacement VARCHAR(1000),
  content     VARCHAR(2000),
  enabled     TINYINT       NOT NULL DEFAULT 1,
  sort_order  INT           NOT NULL DEFAULT 0,
  created_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted     TINYINT       NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_guidance_rule_type ON guidance_rule (rule_type, enabled, sort_order);
