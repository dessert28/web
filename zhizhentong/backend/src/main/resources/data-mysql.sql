-- ============================================================
-- 种子数据（MySQL 8 专用）
-- 与 data.sql 保持语义一致，适配 MySQL 8 语法：
--   · MERGE INTO ... KEY (...) 改写为 INSERT INTO ... ON DUPLICATE KEY UPDATE
--   · TRUE / FALSE 改写为 1 / 0
-- ============================================================

SET NAMES utf8mb4;

-- 演示账号：demo / demo1234
INSERT INTO sys_user (username, password_hash, role) VALUES
  ('demo', '$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG', 'PATIENT');

-- 默认院区
INSERT INTO hospital (hospital_code, name, level, city, adapter_type) VALUES
  ('Z2-JFL', '浙江大学医学院附属第二医院（解放路院区）（演示）', '三甲', '杭州市上城区解放路78号', 'DEMO');

-- 患者档案
INSERT INTO patient_profile (user_id, birth_year, gender, allergy_json, chronic_json, medication_json) VALUES
  (1, 1965, 'MALE', '["青霉素"]', '["高血压","2型糖尿病"]', '["阿司匹林肠溶片","二甲双胍","氨氯地平"]');

-- 跨院就诊记录
INSERT INTO medical_record (user_id, hospital_code, visit_date, department, diagnosis_brief, ocr_text, file_name, file_size, source) VALUES
  (1, 'Z2-JFL', '2026-09-12', '内分泌科', '2型糖尿病，血糖控制欠佳',
   '空腹血糖 8.4 mmol/L，糖化血红蛋白 7.8%。建议调整饮食结构，三个月后复查糖化血红蛋白。',
   '化验单-20260912.pdf', 184320, 'UPLOAD'),
  (1, 'Z2-BJ', '2026-10-20', '内分泌科', '2型糖尿病复诊',
   '空腹血糖 7.9 mmol/L。患者自述近期在外院已查过血糖，本次未重复开具糖化血红蛋白。',
   '门诊病历-20261020.pdf', 102400, 'UPLOAD'),
  (1, 'Z2-JFL', '2026-11-02', '心血管内科', '原发性高血压 2 级',
   '血压 158/96 mmHg。建议低盐饮食，继续监测，两周后复查。',
   '门诊病历-20261102.pdf', 88064, 'MANUAL'),
  (1, 'Z2-JFL', '2026-11-10', '内分泌科', '2型糖尿病，原发性高血压',
   '血压 152/94 mmHg，空腹血糖 7.6 mmol/L。
处方：
二甲双胍缓释片 0.5g 每日2次 餐后
氨氯地平片 5mg 每日1次 晨起
阿司匹林肠溶片 100mg qd 餐后
建议继续监测血压血糖，三个月后复查。',
   '门诊病历-20261110.pdf', 96256, 'MANUAL');

-- 检查报告样例
DELETE FROM medical_record WHERE file_name IN (
  '胸部正位片-20261008.pdf',
  '胸部CT-20261015.pdf',
  '腹部彩超-20260928.pdf',
  '颈动脉彩超-20261105.pdf',
  '心电图-20261105.pdf',
  '胃镜-20261022.pdf'
);

INSERT INTO medical_record (user_id, hospital_code, visit_date, department, diagnosis_brief, ocr_text, file_name, file_size, source) VALUES
  (1, 'Z2-JFL', '2026-10-08', '呼吸内科', '体检胸片',
   '检查名称：胸部正位片
X线所见：两肺纹理清晰，未见明显实质性病变。心影大小形态在正常范围。双侧肺门不大。双侧膈面光滑，肋膈角锐利。
X线诊断：心肺未见明显异常。',
   '胸部正位片-20261008.pdf', 524288, 'UPLOAD'),
  (1, 'Z2-JFL', '2026-09-28', '消化内科', '腹部超声筛查',
   '检查名称：腹部彩超
超声所见：肝脏大小形态正常，实质回声均匀，肝内血管走行清晰。胆囊大小正常，壁光滑，腔内未见明显异常回声。胰腺显示清晰。脾脏不大。双肾大小形态正常，皮髓质分界清。
超声提示：肝、胆、胰、脾、双肾未见明显异常。',
   '腹部彩超-20260928.pdf', 614400, 'UPLOAD'),
  (1, 'Z2-BJ', '2026-10-15', '呼吸内科', '肺部结节复查',
   '检查名称：胸部 CT 平扫
检查所见：双侧胸廓对称。双肺见散在少许条索影，边界清。右肺上叶见一磨玻璃结节，直径约 4mm。纵隔居中，未见肿大淋巴结。心影不大。双侧胸腔未见积液。
检查结论：1. 右肺上叶磨玻璃结节（约 4mm），建议 6-12 个月复查；2. 双肺少许陈旧性条索影。',
   '胸部CT-20261015.pdf', 2097152, 'UPLOAD'),
  (1, 'Z2-JFL', '2026-10-22', '消化内科', '上腹不适待查',
   '检查名称：胃镜
内镜所见：食管黏膜光滑。贲门开闭好。胃底胃体黏膜光滑，未见溃疡。胃窦黏膜充血水肿，散在糜烂。幽门圆，开闭好。十二指肠球部及降段未见异常。
内镜诊断：慢性非萎缩性胃炎伴糜烂。',
   '胃镜-20261022.pdf', 786432, 'UPLOAD'),
  (1, 'Z2-BJ', '2026-11-05', '心血管内科', '高血压靶器官评估',
   '检查名称：颈动脉彩超
超声所见：双侧颈总动脉内中膜略增厚，右侧厚约 1.1mm。右侧颈动脉分叉处见强回声斑块，大小约 3.2×1.8mm，管腔未见明显狭窄。
超声提示：双侧颈动脉内中膜增厚伴右侧斑块形成。',
   '颈动脉彩超-20261105.pdf', 552960, 'UPLOAD'),
  (1, 'Z2-JFL', '2026-11-05', '心血管内科', '高血压常规检查',
   '检查名称：十二导联心电图
心电图特征：窦性心律，心率 72 次/分。PR 间期 160ms，QRS 时限 96ms，QT/QTc 400/420ms。ST 段无明显偏移。T 波直立。
心电图诊断：窦性心律，大致正常心电图。',
   '心电图-20261105.pdf', 307200, 'UPLOAD');

-- 预约单
INSERT INTO booking_order (user_id, hospital_code, department, visit_time, status, external_order_no, remark) VALUES
  (1, 'Z2-JFL', '内分泌科', '2026-11-15 08:30:00', 'CONFIRMED', 'Z2-JFL-1001', '空腹抽血，需禁食'),
  (1, 'Z2-JFL', '心血管内科', '2026-11-22 14:00:00', 'CREATED', NULL, NULL);

-- 提醒任务
INSERT INTO reminder_task (user_id, ref_type, ref_id, title, detail, reason, due_at, status) VALUES
  (1, 'BOOKING', 1, '明天早上空腹抽血，今晚 22 点后禁食',
   '内分泌科复诊需要空腹血糖，请从今晚 22 点后停止进食，可少量饮水。',
   '距就诊还有 24 小时，且该科室开具了空腹抽血项目', '2026-11-14 00:30:00', 'PENDING');

-- 两个 Mock 院区（幂等）
INSERT INTO hospital (hospital_code, name, level, city, adapter_type) VALUES
  ('Z2-JFL', '浙江大学医学院附属第二医院（解放路院区）（演示）', '三甲', '杭州', 'DEMO'),
  ('Z2-BJ', '浙江大学医学院附属第二医院（滨江院区）（演示）', '三甲', '杭州', 'DEMO')
ON DUPLICATE KEY UPDATE
  name = VALUES(name),
  level = VALUES(level),
  city = VALUES(city),
  adapter_type = VALUES(adapter_type);

-- 院内地点 —— 浙大二院解放路院区
DELETE FROM hospital_place WHERE hospital_code = 'Z2-JFL';

INSERT INTO hospital_place (hospital_code, place_type, department, name, building, floor, directions, open_hours, est_minutes, sort_order, data_quality) VALUES
  ('Z2-JFL', 'REGISTER', NULL, '一站式综合服务中心（挂号 / 收费 / 医保审核 / 检查预约）',
   '10号楼（名医馆）', '1F',
   '10号楼1楼设有综合服务中心，任一窗口可办理门诊相关医事服务（咨询、挂号收费、医保审核、医疗证明盖章、检查预约）。',
   '门诊时间 7:00-17:00', 15, 10, 'REAL'),
  ('Z2-JFL', 'PHARMACY', NULL, '门诊药房',
   '9号楼', '1F',
   '门诊药房位于9号楼1楼。先完成缴费，再凭取药单取药。',
   '门诊时间 7:00-17:00', 20, 80, 'REAL'),
  ('Z2-JFL', 'LAB', NULL, '检验抽血 / 超声 / 心电图',
   '10号楼（名医馆）', '4F',
   '10号楼4楼设检验抽血、超声诊断、心脏超声、心电图；常规检查不出楼即可完成。',
   '门诊时间 7:00-17:00', 30, 20, 'REAL'),
  ('Z2-JFL', 'EXAM', NULL, 'CT / 核磁共振',
   '10号楼（名医馆）', '2F',
   '10号楼2楼设CT、核磁共振等检查。',
   '门诊时间 7:00-17:00', 40, 40, 'REAL'),
  ('Z2-JFL', 'EXAM', NULL, 'X线摄影',
   '3号楼（B）', '1F',
   'X线摄影位于3号楼(B)1楼。',
   '门诊时间 7:00-17:00', 20, 41, 'REAL'),
  ('Z2-JFL', 'EXAM', NULL, '内镜预约处',
   '9号楼', '3F',
   '内镜预约位于9号楼3楼，需先预约再按约定时间前往。',
   '门诊时间 7:00-17:00', 30, 42, 'REAL'),
  ('Z2-JFL', 'CLINIC', '内分泌科', '糖尿病中心',
   '7号楼', '2F',
   '糖尿病中心位于7号楼2楼（解放路78号院区一侧）。',
   '门诊时间 7:00-17:00', 60, 50, 'REAL'),
  ('Z2-JFL', 'CLINIC', NULL, '疼痛门诊',
   '9号楼', '4F',
   '疼痛门诊位于9号楼4楼。',
   '门诊时间 7:00-17:00', 60, 51, 'REAL'),
  ('Z2-JFL', 'CASHIER', NULL, '收费窗口（一站式综合服务中心内）',
   '10号楼（名医馆）', '1F',
   '挂号、收费、医保审核在同一层，任一窗口可办理；自助机也可缴费。具体窗口以现场叫号为准。',
   '门诊时间 7:00-17:00', 10, 70, 'SAMPLE'),
  ('Z2-JFL', 'REPORT', NULL, '自助报告打印机 / 报告查询',
   '10号楼（名医馆）', '1F',
   '血常规、生化类报告一般当天可打印；影像类报告见报告单上注明的领取时间。',
   '门诊时间 7:00-17:00', 10, 60, 'SAMPLE'),
  ('Z2-JFL', 'EXAM', '心血管内科', '平板运动试验',
   '9号楼', '5F',
   '平板运动试验位于9号楼5楼。',
   '门诊时间 7:00-17:00', 40, 43, 'REAL'),
  ('Z2-JFL', 'CLINIC', NULL, '名医门诊诊间',
   '10号楼（名医馆）', '5F-7F',
   '名医门诊诊间位于10号楼5至7楼；保健名医的门诊大多安排在此。',
   '门诊时间 7:00-17:00', 60, 52, 'REAL'),
  ('Z2-JFL', 'EXAM', NULL, '骨髓室',
   '9号楼', '11F',
   '骨髓室位于9号楼11楼。',
   '门诊时间 7:00-17:00', 30, 44, 'REAL'),
  ('Z2-JFL', 'PHARMACY', NULL, '急诊药房',
   '8号楼', '2F',
   '急诊药房位于8号楼2楼，24小时服务急诊患者。',
   '全天', 15, 81, 'REAL');

INSERT INTO hospital_place (hospital_code, place_type, department, name, building, floor, directions, open_hours, est_minutes, sort_order, data_quality) VALUES
  ('Z2-JFL', 'REGISTER', NULL, '门诊挂号（9号楼）',
   '9号楼', '待确认',
   '本院的门诊挂号与收费分散在多栋楼，9号楼设门诊挂号与收费窗口；具体楼层请以现场指示牌为准。',
   '门诊时间 7:00-17:00', 15, 11, 'SAMPLE');

-- 院内地点 —— 滨江院区
DELETE FROM hospital_place WHERE hospital_code = 'Z2-BJ';

INSERT INTO hospital_place (hospital_code, place_type, department, name, building, floor, directions, open_hours, est_minutes, sort_order, data_quality) VALUES
  ('Z2-BJ', 'REGISTER', NULL, '门诊大厅（挂号 / 收费 / 医保审核）',
   '门诊楼', '1F',
   '滨江院区楼栋与楼层为示意数据，请以现场指示牌为准。挂号、收费、医保审核在门诊大厅同一层办理。',
   '门诊时间 8:00-17:00', 15, 10, 'SAMPLE'),
  ('Z2-BJ', 'LAB', NULL, '检验科采血窗口',
   '门诊楼', '2F',
   '空腹抽血请先到采血窗口取号。具体位置以现场指示牌为准。',
   '门诊时间 7:30-17:00', 20, 20, 'SAMPLE'),
  ('Z2-BJ', 'CLINIC', '骨科', '骨科诊区',
   '门诊楼', '3F',
   '骨科诊区位置为示意数据，请以现场指示牌为准。',
   '门诊时间 8:00-17:00', 15, 30, 'SAMPLE'),
  ('Z2-BJ', 'CLINIC', '心血管内科', '心血管内科诊区',
   '门诊楼', '3F',
   '心血管内科诊区位置为示意数据，请以现场指示牌为准。',
   '门诊时间 8:00-17:00', 15, 31, 'SAMPLE'),
  ('Z2-BJ', 'CLINIC', '消化内科', '消化内科诊区',
   '门诊楼', '3F',
   '消化内科诊区位置为示意数据，请以现场指示牌为准。',
   '门诊时间 8:00-17:00', 15, 32, 'SAMPLE'),
  ('Z2-BJ', 'CLINIC', '神经内科', '神经内科诊区',
   '门诊楼', '4F',
   '神经内科诊区位置为示意数据，请以现场指示牌为准。',
   '门诊时间 8:00-17:00', 15, 33, 'SAMPLE'),
  ('Z2-BJ', 'CLINIC', '内分泌科', '内分泌科诊区',
   '门诊楼', '4F',
   '内分泌科诊区位置为示意数据，请以现场指示牌为准。',
   '门诊时间 8:00-17:00', 15, 34, 'SAMPLE'),
  ('Z2-BJ', 'CLINIC', '全科医学科', '全科医学科诊区',
   '门诊楼', '2F',
   '全科医学科诊区位置为示意数据，请以现场指示牌为准。',
   '门诊时间 8:00-17:00', 15, 35, 'SAMPLE'),
  ('Z2-BJ', 'EXAM', NULL, '影像中心（CT / 磁共振 / X 线）',
   '医技楼', '1F',
   '影像检查位置为示意数据，请以现场指示牌为准。部分项目需要提前预约。',
   '门诊时间 8:00-17:00', 30, 40, 'SAMPLE'),
  ('Z2-BJ', 'EXAM', NULL, '超声与心电图室',
   '医技楼', '2F',
   '超声、心电图位置为示意数据，请以现场指示牌为准。',
   '门诊时间 8:00-17:00', 20, 41, 'SAMPLE'),
  ('Z2-BJ', 'REPORT', NULL, '自助报告打印机 / 报告查询台',
   '门诊楼', '1F',
   '多数检查报告可在自助机打印，位置为示意数据，请以现场指示牌为准。',
   '门诊时间 8:00-17:00', 10, 60, 'SAMPLE'),
  ('Z2-BJ', 'CASHIER', NULL, '收费窗口',
   '门诊楼', '1F',
   '门诊大厅设收费窗口与自助机。位置为示意数据，请以现场指示牌为准。',
   '门诊时间 8:00-17:00', 10, 70, 'SAMPLE'),
  ('Z2-BJ', 'PHARMACY', NULL, '门诊药房',
   '门诊楼', '1F',
   '门诊药房位置为示意数据。先完成缴费，再凭取药单取药。',
   '门诊时间 8:00-17:00', 20, 80, 'SAMPLE');

-- 院方接入凭据（演示用）
INSERT INTO hospital_credential (hospital_code, app_key, app_secret, label, contact, enabled) VALUES
  ('Z2-JFL', 'z2jfl-demo-key',
   'z2jfl-demo-secret-please-rotate-in-production',
   'DEMO', '信息科 0571-87783777', 1)
ON DUPLICATE KEY UPDATE
  hospital_code = VALUES(hospital_code),
  app_secret = VALUES(app_secret),
  label = VALUES(label),
  contact = VALUES(contact),
  enabled = VALUES(enabled);

-- 院方调阅演示数据
DELETE FROM patient_binding WHERE match_code = 'DEMO2026';
INSERT INTO patient_binding (user_id, hospital_code, match_code, enabled) VALUES
  (1, 'Z2-JFL', 'DEMO2026', 1);

DELETE FROM access_preference WHERE user_id = 1;
INSERT INTO access_preference (user_id, auto_grant) VALUES (1, 1);

-- 管理端 / 医生端演示账号
INSERT INTO sys_user (username, display_name, password_hash, role, enabled) VALUES
  ('admin', '院方管理员', '$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG', 'ADMIN', 1),
  ('doctor', '王医生', '$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG', 'DOCTOR', 1)
ON DUPLICATE KEY UPDATE
  display_name = VALUES(display_name),
  password_hash = VALUES(password_hash),
  role = VALUES(role),
  enabled = VALUES(enabled);

-- 系统公告种子
DELETE FROM sys_notice WHERE title IN (
  '门诊时间调整：11 月 25 日起周六门诊 8:00-12:00',
  '流感高发期，发热患者请先到发热门诊分诊',
  '【草稿】12 月大型义诊活动安排'
);

INSERT INTO sys_notice (title, content, level, pinned, status, published_at) VALUES
  ('门诊时间调整：11 月 25 日起周六门诊 8:00-12:00',
   '为方便上班族就诊，自 11 月 25 日起，周六门诊时间调整为 8:00-12:00。请提前在预约页面选择对应时段，并按预约时间到院。',
   'INFO', 0, 'PUBLISHED', '2026-11-18 09:00:00'),

  ('流感高发期，发热患者请先到发热门诊分诊',
   '近期流感就诊人数明显增加。如有发热、咳嗽等症状，请先到发热门诊分诊，不要直接前往普通门诊候诊区，以免交叉感染。',
   'WARN', 1, 'PUBLISHED', '2026-11-20 08:00:00'),

  ('【草稿】12 月大型义诊活动安排',
   '草稿：活动时间、地点与参与科室尚未最终确定，请勿对外发布。',
   'INFO', 0, 'DRAFT', NULL);

-- 院方知识库文档种子
DELETE FROM knowledge_doc WHERE title IN (
  '解放路院区空腹抽血须知',
  '内分泌科就诊指南'
);

INSERT INTO knowledge_doc (title, doc_type, hospital_code, department, content, status, effective_from, expire_at, chunk_count, indexed_at) VALUES
  ('解放路院区空腹抽血须知',
   'NOTICE',
   'Z2-JFL',
   NULL,
   '空腹抽血项目（如空腹血糖、肝功能、血脂检查）需在检查前 8 至 12 小时内禁食，可少量饮用白开水，避免饮用咖啡、浓茶、牛奶及含糖饮料。

解放路院区常规检验抽血位于 10 号楼（名医馆）4 楼检验抽血窗口，建议于门诊时间 7:00 至 10:00 前往取号排队，慢病常规晨间口服药是否随水服用请遵医嘱。',
   'ACTIVE',
   '2026-01-01',
   NULL,
   2,
   '2026-11-14 08:00:00'),

  ('内分泌科就诊指南',
   'DEPARTMENT_INTRO',
   NULL,
   '内分泌科',
   '内分泌科主要诊治糖尿病、甲状腺疾病、高尿酸血症与痛风、骨质疏松及垂体肾上腺相关代谢疾病。

初诊或跨院复诊患者建议携带近 3 个月的空腹及餐后血糖记录、糖化血红蛋白（HbA1c）化验单、肝肾功能报告以及正在使用的降糖药物清单，以便医生评估调药方案。',
   'ACTIVE',
   '2026-01-01',
   NULL,
   2,
   '2026-11-14 08:00:00');
