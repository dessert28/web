-- ============================================================
-- 演示扩展数据（MySQL 8 专用，与 data-demo.sql 语义一致）
--
-- 目的：让所有演示页面都有不同状态、不同种类、不同院区的数据，
-- 而不是只有 demo 患者的一条主链路。
-- 所有记录都带可识别的删除条件，data.sql 在多个测试上下文重复执行时幂等。
-- 时间基准：**启动当天**。日期用 DATE_ADD(..., INTERVAL ...) 从演示基准日
-- 2026-12-26 平移过来，历史记录与预约的相对位置保持不变。
-- ============================================================

-- ---------------- 清理本文件写入的演示数据 ----------------
DELETE FROM doctor_brief_token WHERE id = 1701;
DELETE FROM booking_queue_state WHERE external_order_no LIKE 'DEMO-BK-%';
DELETE FROM his_push_batch WHERE batch_id IN ('DEMO-PUSH-001', 'DEMO-PUSH-002');
DELETE FROM hospital_credential WHERE app_key = 'z2bj-demo-key';
DELETE FROM access_audit WHERE id BETWEEN 1601 AND 1605;
DELETE FROM visit_evaluation WHERE booking_id IN (SELECT id FROM booking_order WHERE external_order_no LIKE 'DEMO-BK-%');
DELETE FROM reminder_task WHERE dedupe_key LIKE 'DEMO-DATA|%';
DELETE FROM medical_record WHERE file_name LIKE '演示病历-%';
DELETE FROM follow_up_feedback WHERE plan_id IN (1301, 1302, 1303);
DELETE FROM care_message WHERE id BETWEEN 1401 AND 1404;
DELETE FROM follow_up_plan WHERE id IN (1301, 1302, 1303);
DELETE FROM medication_plan WHERE id BETWEEN 1201 AND 1204;
DELETE FROM self_metric WHERE id BETWEEN 1101 AND 1110;
DELETE FROM family_member WHERE id IN (1001, 1002);
DELETE FROM booking_order WHERE external_order_no LIKE 'DEMO-BK-%';
DELETE FROM consultation_message WHERE consultation_id IN (1001, 1002);
DELETE FROM consultation WHERE id IN (1001, 1002);
DELETE FROM medicine WHERE id BETWEEN 1801 AND 1810;
DELETE FROM weekly_report WHERE title LIKE '演示-%';
DELETE FROM shared_resource WHERE title LIKE '演示-%';
DELETE FROM chat_room_message WHERE id BETWEEN 1501 AND 1505;
DELETE FROM sys_notice WHERE title LIKE '演示-%';
DELETE FROM knowledge_doc WHERE title LIKE '演示-%';
DELETE FROM patient_binding WHERE match_code IN ('PAT-2026-02', 'PAT-2026-03');
DELETE FROM access_preference WHERE user_id IN (SELECT id FROM sys_user WHERE username IN ('patient2', 'patient3'));
DELETE FROM patient_profile WHERE user_id IN (SELECT id FROM sys_user WHERE username IN ('patient2', 'patient3'));
DELETE FROM sys_admin_hospital WHERE admin_user_id IN (SELECT id FROM sys_user WHERE username = 'admin2');
DELETE FROM doctor_schedule WHERE doctor_id BETWEEN 14 AND 35;
DELETE FROM doctor WHERE id BETWEEN 14 AND 35;

-- ---------------- 扩展账号（密码均为 demo1234，存在则只更新） ----------------
INSERT INTO sys_user (username, display_name, password_hash, role, enabled)
SELECT 'patient2', '李阿姨', '$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG', 'PATIENT', 1
FROM sys_user WHERE username = 'demo'
  AND NOT EXISTS (SELECT 1 FROM sys_user u WHERE u.username = 'patient2');
INSERT INTO sys_user (username, display_name, password_hash, role, enabled)
SELECT 'patient3', '张先生', '$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG', 'PATIENT', 1
FROM sys_user WHERE username = 'demo'
  AND NOT EXISTS (SELECT 1 FROM sys_user u WHERE u.username = 'patient3');
INSERT INTO sys_user (username, display_name, password_hash, role, enabled)
SELECT 'doctor2', '赵医生', '$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG', 'DOCTOR', 1
FROM sys_user WHERE username = 'demo'
  AND NOT EXISTS (SELECT 1 FROM sys_user u WHERE u.username = 'doctor2');
INSERT INTO sys_user (username, display_name, password_hash, role, enabled)
SELECT 'admin2', '滨江院区管理员', '$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG', 'ADMIN', 1
FROM sys_user WHERE username = 'demo'
  AND NOT EXISTS (SELECT 1 FROM sys_user u WHERE u.username = 'admin2');

UPDATE sys_user SET display_name = '李阿姨', role = 'PATIENT', enabled = 1 WHERE username = 'patient2';
UPDATE sys_user SET display_name = '张先生', role = 'PATIENT', enabled = 1 WHERE username = 'patient3';
UPDATE sys_user SET display_name = '赵医生', role = 'DOCTOR', enabled = 1 WHERE username = 'doctor2';
UPDATE sys_user SET display_name = '滨江院区管理员', role = 'ADMIN', enabled = 1 WHERE username = 'admin2';

INSERT INTO patient_profile (user_id, birth_year, gender, allergy_json, chronic_json, medication_json)
SELECT u.id, 1978, 'FEMALE', '[]', '["高脂血症"]', '["阿托伐他汀钙片"]'
FROM sys_user u WHERE u.username = 'patient2'
  AND NOT EXISTS (SELECT 1 FROM patient_profile p WHERE p.user_id = u.id);

INSERT INTO patient_profile (user_id, birth_year, gender, allergy_json, chronic_json, medication_json)
SELECT u.id, 1990, 'MALE', '["头孢类"]', '["过敏性鼻炎"]', '["氯雷他定片"]'
FROM sys_user u WHERE u.username = 'patient3'
  AND NOT EXISTS (SELECT 1 FROM patient_profile p WHERE p.user_id = u.id);

UPDATE doctor SET user_id = (SELECT u.id FROM sys_user u WHERE u.username = 'doctor2') WHERE id = 2;
INSERT INTO sys_admin_hospital (admin_user_id, hospital_code)
SELECT u.id, 'Z2-BJ' FROM sys_user u
WHERE u.username = 'admin2'
  AND NOT EXISTS (SELECT 1 FROM sys_admin_hospital s
                  WHERE s.admin_user_id = u.id AND s.hospital_code = 'Z2-BJ');

-- ---------------- 更多医生（覆盖其余科室，目录/排班更完整） ----------------
INSERT INTO doctor (id, user_id, hospital_code, department_id, name, title, specialty, intro, enabled) VALUES
  (14, NULL, 'Z2-JFL', 14, '徐医生（演示）', '副主任医师', '咳嗽、哮喘、呼吸道感染', '擅长呼吸系统常见病与慢阻肺管理。', 1),
  (15, NULL, 'Z2-JFL', 15, '朱医生（演示）', '主治医师', '肾炎、肾病综合征', '擅长慢性肾脏病随访与用药指导。', 1),
  (16, NULL, 'Z2-JFL', 16, '胡医生（演示）', '主任医师', '肝胆、胃肠、甲状腺外科', '擅长普外科微创手术评估。', 1),
  (17, NULL, 'Z2-JFL', 17, '林医生（演示）', '副主任医师', '泌尿系结石、前列腺疾病', '擅长泌尿外科常见病诊疗。', 1),
  (18, NULL, 'Z2-JFL', 18, '何医生（演示）', '主任医师', '妇科炎症、月经不调', '擅长妇科常见病与更年期管理。', 1),
  (19, NULL, 'Z2-JFL', 19, '高医生（演示）', '主治医师', '结膜炎、白内障、青光眼', '擅长眼科常见病筛查。', 1),
  (20, NULL, 'Z2-JFL', 20, '罗医生（演示）', '主治医师', '鼻炎、咽炎、耳鸣', '擅长耳鼻咽喉科常见病诊治。', 1),
  (21, NULL, 'Z2-JFL', 21, '梁医生（演示）', '主治医师', '牙体牙髓、牙周疾病', '擅长口腔常见病诊疗与洁牙评估。', 1),
  (22, NULL, 'Z2-JFL', 22, '宋医生（演示）', '副主任医师', '儿童发热、咳嗽、生长发育', '擅长儿科常见病与用药安全。', 1),
  (23, NULL, 'Z2-JFL', 23, '唐医生（演示）', '主治医师', '焦虑、抑郁、失眠', '擅长心理评估与睡眠管理。', 1),
  (24, NULL, 'Z2-JFL', 24, '许医生（演示）', '副主任医师', '情绪障碍、睡眠障碍', '擅长精神卫生科常见病诊治。', 1),
  (25, NULL, 'Z2-BJ', 25, '韩医生（演示）', '副主任医师', '咳嗽、哮喘、肺部感染', '擅长呼吸内科慢病管理。', 1),
  (26, NULL, 'Z2-BJ', 26, '冯医生（演示）', '主治医师', '甲状腺、疝、胃肠外科', '擅长普外科常见病诊疗。', 1),
  (27, NULL, 'Z2-BJ', 27, '邓医生（演示）', '主治医师', '慢性肾脏病、蛋白尿', '擅长肾内科慢病随访。', 1),
  (28, NULL, 'Z2-BJ', 28, '曹医生（演示）', '副主任医师', '泌尿系结石、前列腺增生', '擅长泌尿外科微创治疗。', 1),
  (29, NULL, 'Z2-BJ', 29, '彭医生（演示）', '主任医师', '妇科炎症、宫颈疾病', '擅长妇科常见病诊治。', 1),
  (30, NULL, 'Z2-BJ', 30, '曾医生（演示）', '副主任医师', '孕期保健、产前检查', '擅长围产期管理。', 1),
  (31, NULL, 'Z2-BJ', 31, '肖医生（演示）', '主治医师', '儿童常见病、生长发育', '擅长儿科常见病诊治。', 1),
  (32, NULL, 'Z2-BJ', 32, '田医生（演示）', '主治医师', '近视、结膜炎、干眼', '擅长眼科常见病筛查。', 1),
  (33, NULL, 'Z2-BJ', 33, '董医生（演示）', '主治医师', '鼻炎、咽炎、听力下降', '擅长耳鼻咽喉科常见病。', 1),
  (34, NULL, 'Z2-BJ', 34, '袁医生（演示）', '主治医师', '龋齿、牙周炎、口腔溃疡', '擅长口腔常见病诊疗。', 1),
  (35, NULL, 'Z2-BJ', 35, '潘医生（演示）', '主治医师', '焦虑、失眠、情绪管理', '擅长心理评估与干预。', 1);

-- 新医生排班：2026-12-27 起 14 天，上午/下午各 4 个号源
INSERT INTO doctor_schedule (doctor_id, work_date, period, total_slots, remaining_slots)
SELECT d.id, dt.work_date, p.period, 4, 4
FROM doctor d
CROSS JOIN (
  SELECT DATE_ADD(CURDATE(), INTERVAL 1 DAY) AS work_date UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 2 DAY) UNION ALL
  SELECT DATE_ADD(CURDATE(), INTERVAL 3 DAY) UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 4 DAY) UNION ALL
  SELECT DATE_ADD(CURDATE(), INTERVAL 5 DAY) UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 6 DAY) UNION ALL
  SELECT DATE_ADD(CURDATE(), INTERVAL 7 DAY) UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 8 DAY) UNION ALL
  SELECT DATE_ADD(CURDATE(), INTERVAL 9 DAY) UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 10 DAY) UNION ALL
  SELECT DATE_ADD(CURDATE(), INTERVAL 11 DAY) UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 12 DAY) UNION ALL
  SELECT DATE_ADD(CURDATE(), INTERVAL 13 DAY) UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 14 DAY)
) dt
CROSS JOIN (SELECT 'AM' AS period UNION ALL SELECT 'PM') p
WHERE d.id BETWEEN 14 AND 35;

-- ---------------- 家庭成员（演示账号） ----------------
INSERT INTO family_member (id, owner_user_id, name, relation, birth_year, gender, allergy_json, chronic_json, medication_json) VALUES
  (1001, 1, '母亲（演示）', '母亲', 1952, 'FEMALE', '["磺胺类"]', '["高血压","骨质疏松"]', '["氨氯地平片","碳酸钙D3"]'),
  (1002, 1, '女儿（演示）', '女儿', 2014, 'FEMALE', '[]', '[]', '[]');

-- ---------------- 自测指标（多种类型、跨越数天） ----------------
INSERT INTO self_metric (id, user_id, member_id, metric_type, value1, value2, unit, measured_at, note) VALUES
  (1101, 1, NULL, 'BP', 136.0, 86.0, 'mmHg', DATE_ADD(CURDATE(), INTERVAL -6 DAY), '演示-晨起'),
  (1102, 1, NULL, 'BP', 128.0, 82.0, 'mmHg', DATE_ADD(CURDATE(), INTERVAL -2 DAY), '演示-晨起'),
  (1103, 1, NULL, 'GLUCOSE', 6.8, NULL, 'mmol/L', DATE_ADD(CURDATE(), INTERVAL -1 DAY), '演示-空腹'),
  (1104, 1, NULL, 'WEIGHT', 72.5, NULL, 'kg', DATE_ADD(CURDATE(), INTERVAL -3 DAY), '演示-晨起'),
  (1105, 1, NULL, 'TEMP', 36.6, NULL, '℃', CURDATE(), '演示-正常'),
  (1106, 1, 1001, 'BP', 145.0, 92.0, 'mmHg', DATE_ADD(CURDATE(), INTERVAL -4 DAY), '演示-母亲'),
  (1107, 1, 1001, 'GLUCOSE', 7.4, NULL, 'mmol/L', DATE_ADD(CURDATE(), INTERVAL -2 DAY), '演示-母亲空腹'),
  (1108, 1, 1002, 'TEMP', 37.8, NULL, '℃', DATE_ADD(CURDATE(), INTERVAL -1 DAY), '演示-女儿低热'),
  (1109, 1, 1002, 'WEIGHT', 38.2, NULL, 'kg', DATE_ADD(CURDATE(), INTERVAL -1 DAY), '演示-女儿');

-- ---------------- 用药计划 ----------------
INSERT INTO medication_plan (id, user_id, member_id, drug_name, dose, times, start_date, end_date, enabled) VALUES
  (1201, 1, NULL, '二甲双胍缓释片', '0.5g', '08:00,20:00', DATE_ADD(CURDATE(), INTERVAL -25 DAY), DATE_ADD(CURDATE(), INTERVAL 186 DAY), 1),
  (1202, 1, NULL, '氨氯地平片', '5mg', '07:30', DATE_ADD(CURDATE(), INTERVAL -25 DAY), DATE_ADD(CURDATE(), INTERVAL 186 DAY), 1),
  (1203, 1, NULL, '阿司匹林肠溶片', '100mg', '12:30', DATE_ADD(CURDATE(), INTERVAL -55 DAY), DATE_ADD(CURDATE(), INTERVAL 5 DAY), 0),
  (1204, 1, 1001, '硝苯地平控释片', '30mg', '08:00', DATE_ADD(CURDATE(), INTERVAL -21 DAY), DATE_ADD(CURDATE(), INTERVAL 95 DAY), 1);

-- ---------------- 预约单（多状态、多医生、跨院） ----------------
INSERT INTO booking_order (id, user_id, member_id, hospital_code, department, visit_time, status, external_order_no, remark, doctor_id, doctor_name, version) VALUES
  (2101, 1, NULL, 'Z2-JFL', '内分泌科', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 205200 SECOND), 'CONFIRMED', 'DEMO-BK-101', '空腹抽血复查', 3, '陈医生（演示）', 0),
  (2102, 1, NULL, 'Z2-JFL', '消化内科', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 397800 SECOND), 'CREATED', 'DEMO-BK-102', '胃镜复查咨询', 4, '周医生（演示）', 0),
  (2103, 1, NULL, 'Z2-JFL', '心血管内科', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -482400 SECOND), 'COMPLETED', 'DEMO-BK-103', '高血压复诊', 1, '王医生（演示）', 0),
  (2104, 1, NULL, 'Z2-JFL', '心血管内科', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -291600 SECOND), 'CANCELLED', 'DEMO-BK-104', '临时取消', 1, '王医生（演示）', 0),
  (2105, 1, NULL, 'Z2-JFL', '心血管内科', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 36000 SECOND), 'CONFIRMED', 'DEMO-BK-105', '高血压随访', 1, '王医生（演示）', 0),
  (2106, 1, 1001, 'Z2-JFL', '心血管内科', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 39600 SECOND), 'CONFIRMED', 'DEMO-BK-106', '母亲血压复诊', 1, '王医生（演示）', 0);

INSERT INTO booking_order (id, user_id, member_id, hospital_code, department, visit_time, status, external_order_no, remark, doctor_id, doctor_name, version)
SELECT 2107, u.id, NULL, 'Z2-JFL', '神经内科', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 41400 SECOND), 'CONFIRMED', 'DEMO-BK-107', '头晕复诊', 2, '赵医生（演示）', 0
FROM sys_user u WHERE u.username = 'patient2';

INSERT INTO booking_order (id, user_id, member_id, hospital_code, department, visit_time, status, external_order_no, remark, doctor_id, doctor_name, version)
SELECT 2108, u.id, NULL, 'Z2-BJ', '骨科', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 293400 SECOND), 'CREATED', 'DEMO-BK-108', '膝关节不适', 8, '钱医生（演示）', 0
FROM sys_user u WHERE u.username = 'patient3';

-- 预约评价（对已完成订单）
INSERT INTO visit_evaluation (booking_id, user_id, doctor_id, hospital_code, department, rating, content)
SELECT id, user_id, doctor_id, hospital_code, department, 5, '复诊流程顺畅，医生对用药调整解释得很清楚。'
FROM booking_order WHERE external_order_no = 'DEMO-BK-103';

-- ---------------- 提醒任务（多种类型与状态） ----------------
INSERT INTO reminder_task (id, user_id, member_id, ref_type, ref_id, title, detail, reason, dedupe_key, due_at, status) VALUES
  (1001, 1, NULL, 'BOOKING', 2105, '今天上午心血管内科复诊', '请携带既往病历、正在服用的药物清单和血压记录。', '距就诊不足 24 小时，心血管内科复诊', 'DEMO-DATA|BOOKING|2105', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 28800 SECOND), 'PENDING'),
  (1002, 1, NULL, 'BOOKING', 2101, '内分泌科复查，抽血前需空腹', '请在检查前 8-12 小时禁食，可少量饮用白开水。', '距就诊还有 48 小时，内分泌科需要空腹抽血', 'DEMO-DATA|BOOKING|2101', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 158400 SECOND), 'PENDING'),
  (1003, 1, NULL, 'RECORD', NULL, '血压连续偏高，请复测并记录', '最近两次自测血压 136/86、128/82 mmHg，建议继续晨起测量。', '慢病随访规则：连续自测血压偏高', 'DEMO-DATA|RECORD|BP', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 118800 SECOND), 'PENDING'),
  (1004, 1, NULL, 'PLAN', 1201, '该服药了：二甲双胍缓释片', '剂量 0.5g，按计划 20:00 随餐服用。', '用药计划：每日 20:00', 'DEMO-DATA|PLAN|1201', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 72000 SECOND), 'PENDING'),
  (1005, 1, NULL, 'RECORD', NULL, '已完成：空腹血糖复查提醒', '2026-12-25 已完成空腹血糖自测。', '复查周期到期提醒（已处理）', 'DEMO-DATA|RECORD|DONE', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -54000 SECOND), 'DONE');

-- ---------------- 随访计划 / 反馈 / 医患消息 ----------------
INSERT INTO follow_up_plan (id, doctor_user_id, patient_user_id, title, content, due_date, status) VALUES
  (1301, 3, 1, '高血压 1 周随访', '每天早晚测量血压并记录；如出现头痛、胸闷请及时就诊。', DATE_ADD(CURDATE(), INTERVAL 10 DAY), 'ACTIVE'),
  (1302, 3, 1, '血糖与用药依从性随访', '继续记录空腹血糖，按时服用二甲双胍，下次复诊前整理好记录。', DATE_ADD(CURDATE(), INTERVAL 13 DAY), 'ACTIVE'),
  (1303, 3, 1, '复诊后一周随访', '反馈血压和用药情况，已完成。', DATE_ADD(CURDATE(), INTERVAL -7 DAY), 'DONE');

INSERT INTO follow_up_feedback (id, plan_id, patient_user_id, doctor_user_id, member_id, symptom_change, symptom_note, medication_adherence, medication_note, rechecked, rechecked_date, metric_snapshot, note) VALUES
  (1301, 1301, 1, 3, NULL, 'WORSE', '偶尔晨起头晕', 'OCCASIONAL_MISSED', '有两天忘记晚上服药', 0, NULL, '2026-12-24 血压 128.0/82.0 mmHg；2026-12-25 空腹血糖 6.8 mmol/L', '睡眠较差，想咨询是否需要调整服药时间'),
  (1302, 1303, 1, 3, NULL, 'BETTER', '复诊后头晕减轻', 'REGULAR', '按时服药', 1, DATE_ADD(CURDATE(), INTERVAL -1 DAY), '2026-12-20 血压 136.0/86.0 mmHg', '已按医嘱复查');

INSERT INTO care_message (id, sender_user_id, receiver_user_id, content, read_at) VALUES
  (1401, 3, 1, '您好，请把最近一周的血压记录发给我，复诊时一起评估。', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -140400 SECOND)),
  (1402, 1, 3, '医生您好，最近早上的血压在 128/82 左右，晚上偶尔忘记吃药。', NULL),
  (1403, 3, 1, '收到，晚上那顿可以设个手机提醒；如果连续一周高于 140/90 请提前来院。', NULL),
  (1404, 1, 3, '好的，谢谢医生，我会按时记录。', NULL);

-- ---------------- 医生摘要令牌（演示：已签发一条有效记录） ----------------
INSERT INTO doctor_brief_token (id, user_id, member_id, booking_id, issued_ip, token_hash, expires_at, used_at, revoked, viewer_ip) VALUES
  (1701, 1, NULL, 2105, '127.0.0.1', '5259ada6b946a014a2d7f17019b3ccde97359df97dc981e5c0f91ab7a667ae21', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 32054399 SECOND), NULL, 0, NULL);

-- ---------------- 院区凭据 / HIS 推送 / 队列快照 ----------------
INSERT INTO hospital_credential (hospital_code, app_key, app_secret, label, contact, enabled) VALUES
  ('Z2-BJ', 'z2bj-demo-key', 'z2bj-demo-secret-please-rotate-in-production', 'DEMO', '滨江院区信息科 0571-87780000', 1);

INSERT INTO his_push_batch (id, hospital_code, batch_id, push_type, item_count, applied_count, result, message) VALUES
  (1901, 'Z2-JFL', 'DEMO-PUSH-001', 'PLACES', 16, 16, 'APPLIED', '解放路院区院内地点增量推送成功'),
  (1902, 'Z2-BJ', 'DEMO-PUSH-002', 'PLACES', 8, 0, 'FAILED', '仿真院方返回 500，等待重试');

INSERT INTO booking_queue_state (id, external_order_no, hospital_code, department, queue_no, pickup_code, state, current_called_no, ahead_count, wait_minutes, room, source, reported_at) VALUES
  (1801, 'DEMO-BK-101', 'Z2-JFL', '内分泌科', 'A023', 'P-023', 'WAITING', 'A019', 4, 25, '10号楼 4F 内分泌诊区', 'HIS', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 30600 SECOND)),
  (1802, 'DEMO-BK-105', 'Z2-JFL', '心血管内科', 'B007', 'Q-007', 'IN_CONSULT', 'B007', 0, 0, '7号楼 2F 心血管内科诊区', 'HIS', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL 34800 SECOND));

-- ---------------- 调阅审计（多动作、不同院区） ----------------
INSERT INTO access_audit (id, user_id, doctor_id, hospital_code, app_key, action, visit_date, record_ids, item_count, archived, client_ip) VALUES
  (1601, 1, NULL, 'Z2-JFL', 'BRIEF_ANON', 'BRIEF_VIEW_OK', DATE_ADD(CURDATE(), INTERVAL -6 DAY), '1,2,3', 3, 0, '127.0.0.1'),
  (1602, 1, NULL, 'Z2-JFL', 'BRIEF_ANON', 'BRIEF_VIEW_EXPIRED', DATE_ADD(CURDATE(), INTERVAL -5 DAY), NULL, 0, 0, '127.0.0.1'),
  (1603, 1, NULL, 'Z2-JFL', 'BRIEF_ANON', 'BRIEF_VIEW_REPLAY', DATE_ADD(CURDATE(), INTERVAL -5 DAY), NULL, 0, 0, '127.0.0.1'),
  (1604, 1, 1, 'Z2-JFL', 'DOCTOR:3', 'DOCTOR_DENIED', DATE_ADD(CURDATE(), INTERVAL -1 DAY), NULL, 0, 0, '127.0.0.1'),
  (1605, 1, NULL, 'Z2-BJ', 'z2jfl-demo-key', 'VIEW_REPORT_LIST', DATE_ADD(CURDATE(), INTERVAL -8 DAY), NULL, 0, 0, '127.0.0.1');

-- ---------------- 患者授权绑定 ----------------
INSERT INTO patient_binding (user_id, hospital_code, match_code, enabled)
SELECT u.id, 'Z2-JFL', 'PAT-2026-02', 1 FROM sys_user u WHERE u.username = 'patient2'
  AND NOT EXISTS (SELECT 1 FROM patient_binding b WHERE b.match_code = 'PAT-2026-02');
INSERT INTO patient_binding (user_id, hospital_code, match_code, enabled)
SELECT u.id, 'Z2-BJ', 'PAT-2026-03', 1 FROM sys_user u WHERE u.username = 'patient3'
  AND NOT EXISTS (SELECT 1 FROM patient_binding b WHERE b.match_code = 'PAT-2026-03');
INSERT INTO access_preference (user_id, auto_grant)
SELECT u.id, 1 FROM sys_user u WHERE u.username IN ('patient2', 'patient3')
  AND NOT EXISTS (SELECT 1 FROM access_preference a WHERE a.user_id = u.id);

-- ---------------- 近期病历（让时间轴有 12 月的记录） ----------------
INSERT INTO medical_record (id, user_id, member_id, hospital_code, visit_date, department, diagnosis_brief, ocr_text, file_name, file_size, source) VALUES
  (1901, 1, NULL, 'Z2-JFL', DATE_ADD(CURDATE(), INTERVAL -6 DAY), '心血管内科', '原发性高血压复诊',
   '血压 132/84 mmHg。继续当前降压方案，建议低盐饮食，每日晨起自测血压并记录。',
   '演示病历-20261220-心血管内科.pdf', 65536, 'MANUAL'),
  (1902, 1, NULL, 'Z2-BJ', DATE_ADD(CURDATE(), INTERVAL -8 DAY), '内分泌科', '2型糖尿病复查',
   '空腹血糖 6.8 mmol/L，糖化血红蛋白 6.9%。继续饮食控制与二甲双胍治疗，3 个月后复查。',
   '演示病历-20261218-内分泌科.pdf', 73728, 'UPLOAD'),
  (1903, 1, 1001, 'Z2-JFL', DATE_ADD(CURDATE(), INTERVAL -14 DAY), '心血管内科', '母亲血压控制评估',
   '血压 145/92 mmHg，建议调整氨氯地平服用时间并加强家庭血压监测。',
   '演示病历-20261212-母亲.pdf', 61440, 'MANUAL');

-- ---------------- 在线咨询（多条会话、不同状态） ----------------
INSERT INTO consultation (id, user_id, doctor_id, title, symptom, status) VALUES
  (1001, 1, 3, '高血压复诊咨询', '最近晨起血压 128/82 mmHg，偶尔忘记晚上服药。', 'OPEN'),
  (1002, 1, 3, '血糖复查咨询', '空腹血糖 6.8 mmol/L，想了解是否需要调整用药。', 'CLOSED');

INSERT INTO consultation_message (id, consultation_id, sender_id, sender_role, content) VALUES
  (1501, 1001, 1, 'PATIENT', '医生您好，最近晨起血压 128/82，晚上偶尔忘记吃药，需要调整吗？'),
  (1502, 1001, 3, 'DOCTOR', '先保持当前剂量，建议设置晚间用药提醒，连续记录一周血压后复诊。'),
  (1503, 1001, 1, 'PATIENT', '好的，我先记录下来，谢谢医生。'),
  (1504, 1002, 1, 'PATIENT', '最近空腹血糖 6.8，是否需要加量？'),
  (1505, 1002, 3, 'DOCTOR', '暂不建议自行加量，请继续饮食控制和监测，带记录来复诊。');

-- ---------------- 药品 / 周报 / 资源 / 公告 / 知识库 / 聊天室 ----------------
INSERT INTO medicine (id, hospital_code, name, category, spec, stock, price, usage_count, enabled) VALUES
  (1801, 'Z2-JFL', '硝苯地平控释片', '降压药', '30mg*14片', 160, 32.00, 112, 1),
  (1802, 'Z2-JFL', '阿托伐他汀钙片', '调脂药', '20mg*14片', 210, 39.50, 88, 1),
  (1803, 'Z2-JFL', '氯雷他定片', '抗过敏药', '10mg*10片', 300, 9.80, 76, 1),
  (1804, 'Z2-JFL', '蒙脱石散', '消化系统用药', '3g*10袋', 180, 16.50, 64, 1),
  (1805, 'Z2-JFL', '碳酸钙D3片', '骨科用药', '600mg*60片', 140, 42.00, 43, 1),
  (1806, 'Z2-BJ', '阿托伐他汀钙片', '调脂药', '20mg*14片', 150, 39.50, 57, 1),
  (1807, 'Z2-BJ', '氯雷他定片', '抗过敏药', '10mg*10片', 260, 9.80, 49, 1),
  (1808, 'Z2-BJ', '头孢克肟胶囊', '抗菌药', '0.1g*12粒', 80, 24.00, 31, 1),
  (1809, 'Z2-JFL', '连花清瘟胶囊', '中成药', '0.35g*24粒', 220, 14.50, 69, 1),
  (1810, 'Z2-BJ', '蒙脱石散', '消化系统用药', '3g*10袋', 120, 16.50, 28, 1);

INSERT INTO weekly_report (hospital_code, title, week_start, week_end, content, submitter, status) VALUES
  ('Z2-JFL', '演示-解放路院区第 51 周运营周报', DATE_ADD(CURDATE(), INTERVAL -12 DAY), DATE_ADD(CURDATE(), INTERVAL -6 DAY),
   '本周门诊预约量上升，心血管内科和内分泌科复诊占比最高；完成冬季流感宣教。',
   '院方管理员', 'PUBLISHED'),
  ('Z2-BJ', '演示-滨江院区第 51 周运营周报', DATE_ADD(CURDATE(), INTERVAL -12 DAY), DATE_ADD(CURDATE(), INTERVAL -6 DAY),
   '本周骨科与神经内科预约增长，完成自助机引导标识更新。',
   '滨江院区管理员', 'PUBLISHED'),
  ('Z2-JFL', '演示-解放路院区第 52 周运营周报', DATE_ADD(CURDATE(), INTERVAL -5 DAY), DATE_ADD(CURDATE(), INTERVAL 1 DAY),
   '本周重点关注慢病随访完成率，准备下周义诊排班。',
   '院方管理员', 'SUBMITTED'),
  ('Z2-BJ', '演示-滨江院区第 52 周运营周报', DATE_ADD(CURDATE(), INTERVAL -5 DAY), DATE_ADD(CURDATE(), INTERVAL 1 DAY),
   '草稿：下周计划上线新的检查预约指引。',
   '滨江院区管理员', 'DRAFT');

INSERT INTO shared_resource (hospital_code, title, resource_type, description, url, enabled) VALUES
  ('Z2-JFL', '演示-高血压家庭血压监测指南', 'EDUCATION', '教你在家正确测量血压并记录。', '/services', 1),
  ('Z2-JFL', '演示-糖尿病饮食搭配手册', 'EDUCATION', '一日三餐升糖指数与份量示例。', '/services', 1),
  ('Z2-JFL', '演示-门诊预约与签到流程', 'GUIDE', '从预约到签到的完整步骤。', '/notices', 1),
  ('Z2-BJ', '演示-院内检查楼层导览', 'GUIDE', '检验、影像、心电检查位置说明。', '/visit', 1),
  ('Z2-BJ', '演示-慢病随访登记说明', 'GUIDE', '高血压、糖尿病患者随访登记流程。', '/services', 1);

INSERT INTO sys_notice (title, hospital_code, content, level, pinned, status, published_at) VALUES
  ('演示-解放路院区周末义诊通知', 'Z2-JFL', '本周六上午在门诊楼 1 楼举办高血压与糖尿病义诊，欢迎携带既往检查资料参加。', 'INFO', 0, 'PUBLISHED', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -313200 SECOND)),
  ('演示-滨江院区门诊电梯检修提醒', 'Z2-BJ', '滨江院区门诊楼 2 号电梯本周六上午检修，请优先使用 1 号电梯或楼梯前往各诊区。', 'WARN', 1, 'PUBLISHED', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -230400 SECOND)),
  ('演示-冬季呼吸道疾病防护提示', NULL, '近期流感高发，请佩戴口罩、勤洗手；如有发热咳嗽请先到发热门诊分诊。', 'INFO', 0, 'PUBLISHED', DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -142200 SECOND)),
  ('演示-系统维护公告', NULL, '平台将于本周日 02:00-03:00 进行例行维护，期间可能短暂无法访问。', 'URGENT', 0, 'DRAFT', NULL);

INSERT INTO knowledge_doc (title, doc_type, hospital_code, department, content, status, effective_from, expire_at, chunk_count, indexed_at) VALUES
  ('演示-高血压居家血压监测要点', 'EXAM_GUIDE', 'Z2-JFL', '心血管内科',
   '建议每天早晨起床后和晚上睡前各测量一次血压，测量前静坐 5 分钟，记录收缩压和舒张压。连续 7 天记录有助于医生评估血压控制情况。', 'ACTIVE', DATE_ADD(CURDATE(), INTERVAL -359 DAY), NULL, 2, DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -489600 SECOND)),
  ('演示-糖尿病患者用药注意事项', 'MEDICATION_GUIDE', 'Z2-JFL', '内分泌科',
   '二甲双胍通常随餐或餐后服用以减少胃肠不适；如出现持续恶心、腹泻或低血糖症状，请及时联系医生，不要自行停药或加量。', 'ACTIVE', DATE_ADD(CURDATE(), INTERVAL -359 DAY), NULL, 2, DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -489600 SECOND)),
  ('演示-慢性胃炎复诊与饮食建议', 'DISEASE', 'Z2-BJ', '消化内科',
   '慢性胃炎患者应规律饮食，减少辛辣、浓茶、咖啡和酒精刺激；如出现黑便、呕血、持续上腹痛或体重下降，应尽快复诊。', 'ACTIVE', DATE_ADD(CURDATE(), INTERVAL -359 DAY), NULL, 2, DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -489600 SECOND)),
  ('演示-体检前空腹注意事项', 'NOTICE', 'Z2-BJ', NULL,
   '抽血检查前通常需要空腹 8-12 小时，可少量饮用白开水；高血压患者是否照常服药请提前咨询医生。', 'DRAFT', DATE_ADD(CURDATE(), INTERVAL -359 DAY), NULL, 1, DATE_ADD(CAST(CURDATE() AS DATETIME), INTERVAL -489600 SECOND));

INSERT INTO chat_room_message (id, hospital_code, sender_id, sender_name, sender_role, content) VALUES
  (1501, 'Z2-JFL', 1, 'demo', 'PATIENT', '请问心血管内科周末上午有专家号吗？'),
  (1502, 'Z2-JFL', 3, '王医生', 'DOCTOR', '周六上午有普通门诊，建议提前在预约页面选择时段。'),
  (1503, 'Z2-JFL', 2, '院方管理员', 'ADMIN', '本周六义诊在一楼大厅，现场可测血压和血糖。'),
  (1504, 'Z2-BJ', 1, 'demo', 'PATIENT', '滨江院区停车方便吗？'),
  (1505, 'Z2-BJ', 2, '滨江院区管理员', 'ADMIN', '地下停车场入口在 1 号楼东侧，凭就诊记录可减免 2 小时停车费。');

