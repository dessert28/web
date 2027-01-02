
/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

CREATE DATABASE /*!32312 IF NOT EXISTS*/ `zhidao` /*!40100 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci */ /*!80016 DEFAULT ENCRYPTION='N' */;

USE `zhidao`;
DROP TABLE IF EXISTS `access_audit`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `access_audit` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL COMMENT '被查阅的患者',
  `doctor_id` bigint DEFAULT NULL COMMENT '查阅医生用户 ID；匿名摘要为 NULL',
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '哪个院区来查的',
  `app_key` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '哪套凭据',
  `action` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'VIEW_REPORT_LIST / VIEW_REPORT_DETAIL / ARCHIVED',
  `visit_date` date DEFAULT NULL,
  `record_ids` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `item_count` int NOT NULL DEFAULT '0',
  `archived` tinyint(1) NOT NULL DEFAULT '0',
  `client_ip` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_audit_user_time` (`user_id`,`created_at` DESC),
  KEY `idx_audit_hospital_time` (`hospital_code`,`created_at` DESC)
) ENGINE=InnoDB AUTO_INCREMENT=1606 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院方调阅审计日志';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `access_audit` WRITE;
/*!40000 ALTER TABLE `access_audit` DISABLE KEYS */;
INSERT INTO `access_audit` VALUES (1601,1,NULL,'Z2-JFL','BRIEF_ANON','BRIEF_VIEW_OK','2026-12-20','1,2,3',3,0,'127.0.0.1','2026-12-26 01:03:09'),(1602,1,NULL,'Z2-JFL','BRIEF_ANON','BRIEF_VIEW_EXPIRED','2026-12-21',NULL,0,0,'127.0.0.1','2026-12-26 01:03:09'),(1603,1,NULL,'Z2-JFL','BRIEF_ANON','BRIEF_VIEW_REPLAY','2026-12-21',NULL,0,0,'127.0.0.1','2026-12-26 01:03:09'),(1604,1,1,'Z2-JFL','DOCTOR:3','DOCTOR_DENIED','2026-12-25',NULL,0,0,'127.0.0.1','2026-12-26 01:03:09'),(1605,1,NULL,'Z2-BJ','z2jfl-demo-key','VIEW_REPORT_LIST','2026-12-18',NULL,0,0,'127.0.0.1','2026-12-26 01:03:09');
/*!40000 ALTER TABLE `access_audit` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `access_preference`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `access_preference` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `auto_grant` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_access_pref_user` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者自动授权调阅偏好';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `access_preference` WRITE;
/*!40000 ALTER TABLE `access_preference` DISABLE KEYS */;
INSERT INTO `access_preference` VALUES (1,1,1,'2026-12-26 01:03:09','2026-12-26 01:03:09'),(2,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09'),(3,5,1,'2026-12-26 01:03:09','2026-12-26 01:03:09');
/*!40000 ALTER TABLE `access_preference` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `booking_order`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `booking_order` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `member_id` bigint DEFAULT NULL COMMENT 'NULL=本人；非空=家庭成员 id',
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `department` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `visit_time` datetime NOT NULL,
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED -> CONFIRMED -> COMPLETED，任一状态可 -> CANCELLED',
  `external_order_no` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '对方系统单号，Mock 阶段为空',
  `remark` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `doctor_id` bigint DEFAULT NULL COMMENT '排班医生 id；为空表示按科室挂号',
  `doctor_name` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '医生姓名快照',
  `checkin_at` datetime DEFAULT NULL COMMENT '本地签到时间；不代表院方侧已报到',
  `version` int NOT NULL DEFAULT '0' COMMENT '乐观锁版本',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_booking_user` (`user_id`,`visit_time`),
  KEY `idx_booking_status` (`status`,`visit_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2109 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='预约单。状态迁移由 Service 校验，不依赖数据库约束';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `booking_order` WRITE;
/*!40000 ALTER TABLE `booking_order` DISABLE KEYS */;
INSERT INTO `booking_order` VALUES (1,1,NULL,'Z2-JFL','内分泌科','2026-11-15 08:30:00','CONFIRMED','Z2-JFL-1001','空腹抽血，需禁食',NULL,NULL,NULL,0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,1,NULL,'Z2-JFL','心血管内科','2026-11-22 14:00:00','CREATED',NULL,NULL,NULL,NULL,NULL,0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2101,1,NULL,'Z2-JFL','内分泌科','2026-12-28 09:00:00','CONFIRMED','DEMO-BK-101','空腹抽血复查',3,'陈医生（演示）',NULL,0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2102,1,NULL,'Z2-JFL','消化内科','2026-12-30 14:30:00','CREATED','DEMO-BK-102','胃镜复查咨询',4,'周医生（演示）',NULL,0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2103,1,NULL,'Z2-JFL','心血管内科','2026-12-20 10:00:00','COMPLETED','DEMO-BK-103','高血压复诊',1,'王医生（演示）',NULL,0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2104,1,NULL,'Z2-JFL','心血管内科','2026-12-22 15:00:00','CANCELLED','DEMO-BK-104','临时取消',1,'王医生（演示）',NULL,0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2105,1,NULL,'Z2-JFL','心血管内科','2026-12-26 10:00:00','CONFIRMED','DEMO-BK-105','高血压随访',1,'王医生（演示）',NULL,0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2106,1,1001,'Z2-JFL','心血管内科','2026-12-26 11:00:00','CONFIRMED','DEMO-BK-106','母亲血压复诊',1,'王医生（演示）',NULL,0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2107,4,NULL,'Z2-JFL','神经内科','2026-12-26 11:30:00','CONFIRMED','DEMO-BK-107','头晕复诊',2,'赵医生（演示）',NULL,0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2108,5,NULL,'Z2-BJ','骨科','2026-12-29 09:30:00','CREATED','DEMO-BK-108','膝关节不适',8,'钱医生（演示）',NULL,0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `booking_order` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `booking_queue_state`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `booking_queue_state` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `external_order_no` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `department` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `queue_no` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `pickup_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `state` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'WAITING',
  `current_called_no` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `ahead_count` int DEFAULT NULL,
  `wait_minutes` int DEFAULT NULL,
  `room` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `source` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'HIS',
  `reported_at` timestamp NULL DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_queue_state_order` (`hospital_code`,`external_order_no`)
) ENGINE=InnoDB AUTO_INCREMENT=1803 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院方队列/叫号最近快照（Pull/Push 写入）';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `booking_queue_state` WRITE;
/*!40000 ALTER TABLE `booking_queue_state` DISABLE KEYS */;
INSERT INTO `booking_queue_state` VALUES (1801,'DEMO-BK-101','Z2-JFL','内分泌科','A023','P-023','WAITING','A019',4,25,'10号楼 4F 内分泌诊区','HIS','2026-12-26 00:30:00','2026-12-26 01:03:09','2026-12-26 01:03:09'),(1802,'DEMO-BK-105','Z2-JFL','心血管内科','B007','Q-007','IN_CONSULT','B007',0,0,'7号楼 2F 心血管内科诊区','HIS','2026-12-26 01:40:00','2026-12-26 01:03:09','2026-12-26 01:03:09');
/*!40000 ALTER TABLE `booking_queue_state` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `care_message`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `care_message` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `sender_user_id` bigint NOT NULL,
  `receiver_user_id` bigint NOT NULL,
  `content` varchar(2000) COLLATE utf8mb4_unicode_ci NOT NULL,
  `read_at` timestamp NULL DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_care_msg_pair` (`sender_user_id`,`receiver_user_id`,`created_at`),
  KEY `idx_care_msg_receiver` (`receiver_user_id`,`read_at`)
) ENGINE=InnoDB AUTO_INCREMENT=1405 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医患消息';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `care_message` WRITE;
/*!40000 ALTER TABLE `care_message` DISABLE KEYS */;
INSERT INTO `care_message` VALUES (1401,3,1,'您好，请把最近一周的血压记录发给我，复诊时一起评估。','2026-12-24 01:00:00','2026-12-26 01:03:09',0),(1402,1,3,'医生您好，最近早上的血压在 128/82 左右，晚上偶尔忘记吃药。',NULL,'2026-12-26 01:03:09',0),(1403,3,1,'收到，晚上那顿可以设个手机提醒；如果连续一周高于 140/90 请提前来院。',NULL,'2026-12-26 01:03:09',0),(1404,1,3,'好的，谢谢医生，我会按时记录。',NULL,'2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `care_message` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `chat_message`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `chat_message` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL COMMENT '归属患者；查询必须带，防越权',
  `session_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '前端生成的会话标识，同一用户内区分多次对话',
  `turn_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `role` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'user / assistant',
  `content` text COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '脱敏后的文本；原文不落库',
  `created_at` datetime DEFAULT NULL COMMENT 'MyBatis-Plus 自动填充（MetaTimeHandler）',
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_chat_user_session` (`user_id`,`session_id`,`created_at`),
  KEY `idx_chat_user_time` (`user_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='问诊对话留痕';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `chat_message` WRITE;
/*!40000 ALTER TABLE `chat_message` DISABLE KEYS */;
/*!40000 ALTER TABLE `chat_message` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `chat_room_message`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `chat_room_message` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `sender_id` bigint NOT NULL,
  `sender_name` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `sender_role` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `content` varchar(1000) COLLATE utf8mb4_unicode_ci NOT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_chatroom_hospital` (`hospital_code`,`id`)
) ENGINE=InnoDB AUTO_INCREMENT=1506 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院内聊天室消息';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `chat_room_message` WRITE;
/*!40000 ALTER TABLE `chat_room_message` DISABLE KEYS */;
INSERT INTO `chat_room_message` VALUES (1,'Z2-JFL',1,'demo','PATIENT','请问解放路院区周六上午可以空腹抽血吗？','2026-12-26 01:03:09',0),(2,'Z2-JFL',2,'院方管理员','ADMIN','周六上午检验窗口正常开放，建议 7:00-10:00 前往。','2026-12-26 01:03:09',0),(1501,'Z2-JFL',1,'demo','PATIENT','请问心血管内科周末上午有专家号吗？','2026-12-26 01:03:09',0),(1502,'Z2-JFL',3,'王医生','DOCTOR','周六上午有普通门诊，建议提前在预约页面选择时段。','2026-12-26 01:03:09',0),(1503,'Z2-JFL',2,'院方管理员','ADMIN','本周六义诊在一楼大厅，现场可测血压和血糖。','2026-12-26 01:03:09',0),(1504,'Z2-BJ',1,'demo','PATIENT','滨江院区停车方便吗？','2026-12-26 01:03:09',0),(1505,'Z2-BJ',2,'滨江院区管理员','ADMIN','地下停车场入口在 1 号楼东侧，凭就诊记录可减免 2 小时停车费。','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `chat_room_message` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `consultation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `consultation` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `doctor_id` bigint NOT NULL,
  `title` varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL,
  `symptom` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'OPEN',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_consult_patient` (`user_id`,`created_at`),
  KEY `idx_consult_doctor` (`doctor_id`,`status`)
) ENGINE=InnoDB AUTO_INCREMENT=1003 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='在线咨询会话';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `consultation` WRITE;
/*!40000 ALTER TABLE `consultation` DISABLE KEYS */;
INSERT INTO `consultation` VALUES (1,1,3,'血糖控制咨询','近期空腹血糖偏高，想了解复查和饮食注意事项。','OPEN','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1001,1,3,'高血压复诊咨询','最近晨起血压 128/82 mmHg，偶尔忘记晚上服药。','OPEN','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1002,1,3,'血糖复查咨询','空腹血糖 6.8 mmol/L，想了解是否需要调整用药。','CLOSED','2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `consultation` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `consultation_message`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `consultation_message` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `consultation_id` bigint NOT NULL,
  `sender_id` bigint NOT NULL,
  `sender_role` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL,
  `content` varchar(2000) COLLATE utf8mb4_unicode_ci NOT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_consult_msg` (`consultation_id`,`id`)
) ENGINE=InnoDB AUTO_INCREMENT=1506 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='在线咨询消息';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `consultation_message` WRITE;
/*!40000 ALTER TABLE `consultation_message` DISABLE KEYS */;
INSERT INTO `consultation_message` VALUES (1,1,1,'PATIENT','医生您好，我最近空腹血糖 7.9，需要马上调整用药吗？','2026-12-26 01:03:09',0),(1501,1001,1,'PATIENT','医生您好，最近晨起血压 128/82，晚上偶尔忘记吃药，需要调整吗？','2026-12-26 01:03:09',0),(1502,1001,3,'DOCTOR','先保持当前剂量，建议设置晚间用药提醒，连续记录一周血压后复诊。','2026-12-26 01:03:09',0),(1503,1001,1,'PATIENT','好的，我先记录下来，谢谢医生。','2026-12-26 01:03:09',0),(1504,1002,1,'PATIENT','最近空腹血糖 6.8，是否需要加量？','2026-12-26 01:03:09',0),(1505,1002,3,'DOCTOR','暂不建议自行加量，请继续饮食控制和监测，带记录来复诊。','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `consultation_message` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `department`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `department` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `description` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `location` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `sort_order` int NOT NULL DEFAULT '0',
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_department_hospital` (`hospital_code`,`name`)
) ENGINE=InnoDB AUTO_INCREMENT=14 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='科室信息';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `department` WRITE;
/*!40000 ALTER TABLE `department` DISABLE KEYS */;
INSERT INTO `department` VALUES (1,'Z2-JFL','心血管内科','高血压、冠心病、心律失常等心血管疾病诊治','7号楼 2F',10,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'Z2-JFL','神经内科','头痛、头晕、脑血管病、癫痫等神经系统疾病诊治','7号楼 3F',20,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,'Z2-JFL','内分泌科','糖尿病、甲状腺疾病、代谢性疾病诊治','7号楼 2F（糖尿病中心）',30,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,'Z2-JFL','消化内科','胃肠、肝胆胰疾病诊治与内镜检查','9号楼 3F',40,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,'Z2-JFL','骨科','骨折、关节、脊柱与运动损伤诊治','8号楼 2F',50,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,'Z2-JFL','皮肤科','常见皮肤病、过敏性疾病诊治','8号楼 4F',60,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(7,'Z2-JFL','全科医学科','常见病初诊、慢病管理与健康咨询','10号楼 3F',70,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(8,'Z2-BJ','骨科','骨折、关节、脊柱与运动损伤诊治','1号楼 2F',10,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(9,'Z2-BJ','心血管内科','高血压、冠心病、心律失常等心血管疾病诊治','2号楼 3F',20,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(10,'Z2-BJ','消化内科','胃肠、肝胆胰疾病诊治与内镜检查','2号楼 4F',30,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(11,'Z2-BJ','神经内科','头痛、头晕、脑血管病、癫痫等神经系统疾病诊治','3号楼 2F',40,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(12,'Z2-BJ','内分泌科','糖尿病、甲状腺疾病、代谢性疾病诊治','3号楼 3F',50,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(13,'Z2-BJ','全科医学科','常见病初诊、慢病管理与健康咨询','1号楼 3F',60,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `department` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `doctor`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `doctor` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint DEFAULT NULL,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `department_id` bigint NOT NULL,
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `title` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `specialty` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `intro` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_doctor_dept` (`hospital_code`,`department_id`)
) ENGINE=InnoDB AUTO_INCREMENT=36 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医生资料';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `doctor` WRITE;
/*!40000 ALTER TABLE `doctor` DISABLE KEYS */;
INSERT INTO `doctor` VALUES (1,3,'Z2-JFL',1,'王医生（演示）','主任医师','高血压、冠心病、心力衰竭','从事心血管内科临床工作多年，擅长慢病长期管理。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,6,'Z2-JFL',2,'赵医生（演示）','副主任医师','头痛、头晕、脑血管病','擅长神经系统常见病与急症识别。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,NULL,'Z2-JFL',3,'陈医生（演示）','主任医师','糖尿病、甲状腺疾病','擅长糖尿病个体化治疗与并发症筛查。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,NULL,'Z2-JFL',4,'周医生（演示）','副主任医师','胃肠疾病、内镜诊疗','擅长慢性胃炎、消化道溃疡诊治。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,NULL,'Z2-JFL',5,'吴医生（演示）','主治医师','创伤、关节与脊柱疾病','擅长骨科常见病诊疗与康复指导。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,NULL,'Z2-JFL',6,'郑医生（演示）','主治医师','过敏性皮肤病、湿疹','擅长常见皮肤病规范治疗。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(7,NULL,'Z2-JFL',7,'孙医生（演示）','主治医师','全科常见病、慢病管理','提供初诊评估与转诊建议。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(8,NULL,'Z2-BJ',8,'钱医生（演示）','主任医师','关节疾病、运动损伤','擅长骨关节疾病阶梯治疗。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(9,NULL,'Z2-BJ',9,'冯医生（演示）','副主任医师','高血压、心律失常','擅长心血管慢病管理。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(10,NULL,'Z2-BJ',10,'褚医生（演示）','主治医师','胃肠疾病','擅长消化系统常见病诊治。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(11,NULL,'Z2-BJ',11,'卫医生（演示）','副主任医师','头晕、头痛、睡眠障碍','擅长神经内科常见病诊治。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(12,NULL,'Z2-BJ',12,'蒋医生（演示）','主治医师','糖尿病、甲状腺疾病','擅长内分泌代谢疾病诊疗。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(13,NULL,'Z2-BJ',13,'沈医生（演示）','主治医师','全科常见病','提供初诊与健康管理建议。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(14,NULL,'Z2-JFL',14,'徐医生（演示）','副主任医师','咳嗽、哮喘、呼吸道感染','擅长呼吸系统常见病与慢阻肺管理。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(15,NULL,'Z2-JFL',15,'朱医生（演示）','主治医师','肾炎、肾病综合征','擅长慢性肾脏病随访与用药指导。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(16,NULL,'Z2-JFL',16,'胡医生（演示）','主任医师','肝胆、胃肠、甲状腺外科','擅长普外科微创手术评估。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(17,NULL,'Z2-JFL',17,'林医生（演示）','副主任医师','泌尿系结石、前列腺疾病','擅长泌尿外科常见病诊疗。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(18,NULL,'Z2-JFL',18,'何医生（演示）','主任医师','妇科炎症、月经不调','擅长妇科常见病与更年期管理。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(19,NULL,'Z2-JFL',19,'高医生（演示）','主治医师','结膜炎、白内障、青光眼','擅长眼科常见病筛查。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(20,NULL,'Z2-JFL',20,'罗医生（演示）','主治医师','鼻炎、咽炎、耳鸣','擅长耳鼻咽喉科常见病诊治。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(21,NULL,'Z2-JFL',21,'梁医生（演示）','主治医师','牙体牙髓、牙周疾病','擅长口腔常见病诊疗与洁牙评估。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(22,NULL,'Z2-JFL',22,'宋医生（演示）','副主任医师','儿童发热、咳嗽、生长发育','擅长儿科常见病与用药安全。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(23,NULL,'Z2-JFL',23,'唐医生（演示）','主治医师','焦虑、抑郁、失眠','擅长心理评估与睡眠管理。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(24,NULL,'Z2-JFL',24,'许医生（演示）','副主任医师','情绪障碍、睡眠障碍','擅长精神卫生科常见病诊治。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(25,NULL,'Z2-BJ',25,'韩医生（演示）','副主任医师','咳嗽、哮喘、肺部感染','擅长呼吸内科慢病管理。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(26,NULL,'Z2-BJ',26,'冯医生（演示）','主治医师','甲状腺、疝、胃肠外科','擅长普外科常见病诊疗。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(27,NULL,'Z2-BJ',27,'邓医生（演示）','主治医师','慢性肾脏病、蛋白尿','擅长肾内科慢病随访。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(28,NULL,'Z2-BJ',28,'曹医生（演示）','副主任医师','泌尿系结石、前列腺增生','擅长泌尿外科微创治疗。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(29,NULL,'Z2-BJ',29,'彭医生（演示）','主任医师','妇科炎症、宫颈疾病','擅长妇科常见病诊治。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(30,NULL,'Z2-BJ',30,'曾医生（演示）','副主任医师','孕期保健、产前检查','擅长围产期管理。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(31,NULL,'Z2-BJ',31,'肖医生（演示）','主治医师','儿童常见病、生长发育','擅长儿科常见病诊治。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(32,NULL,'Z2-BJ',32,'田医生（演示）','主治医师','近视、结膜炎、干眼','擅长眼科常见病筛查。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(33,NULL,'Z2-BJ',33,'董医生（演示）','主治医师','鼻炎、咽炎、听力下降','擅长耳鼻咽喉科常见病。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(34,NULL,'Z2-BJ',34,'袁医生（演示）','主治医师','龋齿、牙周炎、口腔溃疡','擅长口腔常见病诊疗。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(35,NULL,'Z2-BJ',35,'潘医生（演示）','主治医师','焦虑、失眠、情绪管理','擅长心理评估与干预。',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `doctor` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `doctor_brief_token`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `doctor_brief_token` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `member_id` bigint DEFAULT NULL COMMENT '摘要所属家庭成员 id（NULL=本人）',
  `booking_id` bigint DEFAULT NULL COMMENT '关联预约单 id（可选）',
  `issued_ip` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '签发时客户端 IP',
  `token_hash` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `expires_at` timestamp NOT NULL,
  `used_at` timestamp NULL DEFAULT NULL,
  `revoked` tinyint(1) NOT NULL DEFAULT '0',
  `revoked_at` timestamp NULL DEFAULT NULL,
  `viewer_ip` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_brief_token_hash` (`token_hash`),
  KEY `idx_brief_token_user` (`user_id`,`created_at`)
) ENGINE=InnoDB AUTO_INCREMENT=1702 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医生端一次性看诊摘要分享令牌';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `doctor_brief_token` WRITE;
/*!40000 ALTER TABLE `doctor_brief_token` DISABLE KEYS */;
INSERT INTO `doctor_brief_token` VALUES (1701,1,NULL,2105,'127.0.0.1','5259ada6b946a014a2d7f17019b3ccde97359df97dc981e5c0f91ab7a667ae21','2027-12-31 15:59:59',NULL,0,NULL,NULL,'2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `doctor_brief_token` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `doctor_schedule`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `doctor_schedule` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `doctor_id` bigint NOT NULL,
  `work_date` date NOT NULL,
  `period` varchar(10) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'AM',
  `total_slots` int NOT NULL DEFAULT '3',
  `remaining_slots` int NOT NULL DEFAULT '3',
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_schedule_doctor_date` (`doctor_id`,`work_date`)
) ENGINE=InnoDB AUTO_INCREMENT=1279 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医生排班号源';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `doctor_schedule` WRITE;
/*!40000 ALTER TABLE `doctor_schedule` DISABLE KEYS */;
INSERT INTO `doctor_schedule` VALUES (1,8,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,8,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,8,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,8,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,8,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,8,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(7,8,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(8,8,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(9,8,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(10,8,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(11,8,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(12,8,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(13,8,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(14,8,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(15,9,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(16,9,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(17,9,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(18,9,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(19,9,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(20,9,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(21,9,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(22,9,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(23,9,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(24,9,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(25,9,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(26,9,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(27,9,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(28,9,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(29,10,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(30,10,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(31,10,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(32,10,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(33,10,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(34,10,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(35,10,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(36,10,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(37,10,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(38,10,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(39,10,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(40,10,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(41,10,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(42,10,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(43,11,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(44,11,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(45,11,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(46,11,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(47,11,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(48,11,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(49,11,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(50,11,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(51,11,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(52,11,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(53,11,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(54,11,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(55,11,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(56,11,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(57,12,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(58,12,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(59,12,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(60,12,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(61,12,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(62,12,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(63,12,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(64,12,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(65,12,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(66,12,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(67,12,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(68,12,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(69,12,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(70,12,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(71,13,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(72,13,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(73,13,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(74,13,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(75,13,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(76,13,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(77,13,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(78,13,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(79,13,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(80,13,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(81,13,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(82,13,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(83,13,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(84,13,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(85,1,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(86,1,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(87,1,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(88,1,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(89,1,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(90,1,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(91,1,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(92,1,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(93,1,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(94,1,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(95,1,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(96,1,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(97,1,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(98,1,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(99,2,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(100,2,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(101,2,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(102,2,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(103,2,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(104,2,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(105,2,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(106,2,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(107,2,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(108,2,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(109,2,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(110,2,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(111,2,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(112,2,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(113,3,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(114,3,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(115,3,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(116,3,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(117,3,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(118,3,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(119,3,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(120,3,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(121,3,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(122,3,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(123,3,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(124,3,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(125,3,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(126,3,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(127,4,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(128,4,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(129,4,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(130,4,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(131,4,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(132,4,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(133,4,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(134,4,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(135,4,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(136,4,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(137,4,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(138,4,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(139,4,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(140,4,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(141,5,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(142,5,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(143,5,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(144,5,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(145,5,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(146,5,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(147,5,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(148,5,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(149,5,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(150,5,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(151,5,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(152,5,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(153,5,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(154,5,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(155,6,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(156,6,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(157,6,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(158,6,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(159,6,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(160,6,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(161,6,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(162,6,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(163,6,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(164,6,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(165,6,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(166,6,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(167,6,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(168,6,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(169,7,'2027-01-02','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(170,7,'2027-01-02','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(171,7,'2027-01-01','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(172,7,'2027-01-01','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(173,7,'2026-12-31','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(174,7,'2026-12-31','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(175,7,'2026-12-30','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(176,7,'2026-12-30','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(177,7,'2026-12-29','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(178,7,'2026-12-29','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(179,7,'2026-12-28','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(180,7,'2026-12-28','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(181,7,'2026-12-27','AM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(182,7,'2026-12-27','PM',3,3,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(256,14,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(257,14,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(258,14,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(259,14,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(260,14,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(261,14,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(262,14,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(263,14,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(264,14,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(265,14,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(266,14,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(267,14,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(268,14,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(269,14,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(270,14,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(271,14,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(272,14,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(273,14,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(274,14,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(275,14,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(276,14,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(277,14,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(278,14,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(279,14,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(280,14,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(281,14,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(282,14,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(283,14,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(284,15,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(285,15,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(286,15,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(287,15,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(288,15,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(289,15,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(290,15,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(291,15,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(292,15,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(293,15,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(294,15,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(295,15,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(296,15,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(297,15,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(298,15,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(299,15,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(300,15,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(301,15,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(302,15,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(303,15,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(304,15,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(305,15,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(306,15,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(307,15,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(308,15,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(309,15,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(310,15,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(311,15,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(312,16,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(313,16,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(314,16,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(315,16,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(316,16,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(317,16,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(318,16,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(319,16,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(320,16,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(321,16,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(322,16,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(323,16,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(324,16,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(325,16,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(326,16,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(327,16,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(328,16,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(329,16,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(330,16,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(331,16,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(332,16,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(333,16,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(334,16,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(335,16,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(336,16,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(337,16,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(338,16,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(339,16,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(340,17,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(341,17,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(342,17,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(343,17,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(344,17,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(345,17,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(346,17,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(347,17,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(348,17,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(349,17,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(350,17,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(351,17,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(352,17,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(353,17,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(354,17,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(355,17,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(356,17,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(357,17,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(358,17,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(359,17,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(360,17,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(361,17,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(362,17,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(363,17,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(364,17,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(365,17,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(366,17,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(367,17,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(368,18,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(369,18,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(370,18,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(371,18,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(372,18,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(373,18,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(374,18,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(375,18,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(376,18,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(377,18,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(378,18,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(379,18,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(380,18,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(381,18,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(382,18,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(383,18,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(384,18,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(385,18,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(386,18,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(387,18,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(388,18,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(389,18,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(390,18,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(391,18,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(392,18,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(393,18,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(394,18,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(395,18,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(396,19,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(397,19,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(398,19,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(399,19,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(400,19,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(401,19,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(402,19,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(403,19,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(404,19,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(405,19,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(406,19,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(407,19,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(408,19,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(409,19,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(410,19,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(411,19,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(412,19,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(413,19,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(414,19,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(415,19,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(416,19,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(417,19,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(418,19,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(419,19,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(420,19,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(421,19,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(422,19,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(423,19,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(424,20,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(425,20,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(426,20,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(427,20,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(428,20,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(429,20,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(430,20,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(431,20,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(432,20,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(433,20,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(434,20,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(435,20,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(436,20,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(437,20,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(438,20,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(439,20,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(440,20,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(441,20,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(442,20,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(443,20,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(444,20,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(445,20,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(446,20,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(447,20,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(448,20,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(449,20,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(450,20,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(451,20,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(452,21,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(453,21,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(454,21,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(455,21,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(456,21,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(457,21,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(458,21,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(459,21,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(460,21,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(461,21,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(462,21,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(463,21,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(464,21,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(465,21,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(466,21,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(467,21,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(468,21,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(469,21,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(470,21,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(471,21,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(472,21,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(473,21,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(474,21,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(475,21,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(476,21,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(477,21,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(478,21,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(479,21,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(480,22,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(481,22,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(482,22,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(483,22,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(484,22,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(485,22,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(486,22,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(487,22,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(488,22,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(489,22,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(490,22,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(491,22,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(492,22,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(493,22,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(494,22,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(495,22,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(496,22,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(497,22,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(498,22,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(499,22,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(500,22,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(501,22,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(502,22,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(503,22,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(504,22,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(505,22,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(506,22,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(507,22,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(508,23,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(509,23,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(510,23,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(511,23,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(512,23,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(513,23,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(514,23,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(515,23,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(516,23,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(517,23,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(518,23,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(519,23,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(520,23,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(521,23,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(522,23,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(523,23,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(524,23,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(525,23,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(526,23,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(527,23,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(528,23,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(529,23,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(530,23,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(531,23,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(532,23,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(533,23,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(534,23,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(535,23,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(536,24,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(537,24,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(538,24,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(539,24,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(540,24,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(541,24,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(542,24,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(543,24,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(544,24,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(545,24,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(546,24,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(547,24,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(548,24,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(549,24,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(550,24,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(551,24,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(552,24,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(553,24,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(554,24,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(555,24,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(556,24,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(557,24,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(558,24,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(559,24,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(560,24,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(561,24,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(562,24,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(563,24,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(564,25,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(565,25,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(566,25,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(567,25,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(568,25,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(569,25,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(570,25,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(571,25,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(572,25,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(573,25,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(574,25,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(575,25,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(576,25,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(577,25,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(578,25,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(579,25,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(580,25,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(581,25,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(582,25,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(583,25,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(584,25,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(585,25,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(586,25,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(587,25,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(588,25,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(589,25,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(590,25,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(591,25,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(592,26,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(593,26,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(594,26,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(595,26,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(596,26,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(597,26,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(598,26,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(599,26,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(600,26,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(601,26,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(602,26,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(603,26,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(604,26,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(605,26,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(606,26,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(607,26,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(608,26,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(609,26,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(610,26,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(611,26,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(612,26,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(613,26,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(614,26,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(615,26,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(616,26,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(617,26,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(618,26,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(619,26,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(620,27,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(621,27,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(622,27,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(623,27,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(624,27,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(625,27,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(626,27,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(627,27,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(628,27,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(629,27,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(630,27,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(631,27,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(632,27,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(633,27,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(634,27,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(635,27,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(636,27,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(637,27,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(638,27,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(639,27,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(640,27,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(641,27,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(642,27,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(643,27,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(644,27,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(645,27,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(646,27,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(647,27,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(648,28,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(649,28,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(650,28,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(651,28,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(652,28,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(653,28,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(654,28,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(655,28,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(656,28,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(657,28,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(658,28,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(659,28,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(660,28,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(661,28,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(662,28,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(663,28,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(664,28,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(665,28,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(666,28,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(667,28,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(668,28,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(669,28,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(670,28,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(671,28,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(672,28,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(673,28,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(674,28,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(675,28,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(676,29,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(677,29,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(678,29,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(679,29,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(680,29,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(681,29,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(682,29,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(683,29,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(684,29,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(685,29,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(686,29,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(687,29,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(688,29,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(689,29,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(690,29,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(691,29,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(692,29,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(693,29,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(694,29,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(695,29,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(696,29,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(697,29,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(698,29,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(699,29,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(700,29,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(701,29,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(702,29,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(703,29,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(704,30,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(705,30,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(706,30,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(707,30,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(708,30,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(709,30,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(710,30,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(711,30,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(712,30,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(713,30,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(714,30,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(715,30,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(716,30,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(717,30,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(718,30,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(719,30,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(720,30,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(721,30,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(722,30,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(723,30,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(724,30,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(725,30,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(726,30,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(727,30,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(728,30,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(729,30,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(730,30,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(731,30,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(732,31,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(733,31,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(734,31,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(735,31,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(736,31,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(737,31,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(738,31,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(739,31,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(740,31,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(741,31,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(742,31,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(743,31,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(744,31,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(745,31,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(746,31,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(747,31,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(748,31,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(749,31,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(750,31,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(751,31,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(752,31,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(753,31,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(754,31,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(755,31,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(756,31,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(757,31,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(758,31,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(759,31,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(760,32,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(761,32,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(762,32,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(763,32,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(764,32,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(765,32,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(766,32,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(767,32,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(768,32,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(769,32,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(770,32,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(771,32,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(772,32,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(773,32,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(774,32,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(775,32,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(776,32,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(777,32,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(778,32,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(779,32,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(780,32,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(781,32,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(782,32,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(783,32,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(784,32,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(785,32,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(786,32,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(787,32,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(788,33,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(789,33,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(790,33,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(791,33,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(792,33,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(793,33,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(794,33,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(795,33,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(796,33,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(797,33,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(798,33,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(799,33,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(800,33,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(801,33,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(802,33,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(803,33,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(804,33,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(805,33,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(806,33,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(807,33,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(808,33,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(809,33,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(810,33,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(811,33,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(812,33,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(813,33,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(814,33,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(815,33,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(816,34,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(817,34,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(818,34,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(819,34,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(820,34,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(821,34,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(822,34,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(823,34,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(824,34,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(825,34,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(826,34,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(827,34,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(828,34,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(829,34,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(830,34,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(831,34,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(832,34,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(833,34,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(834,34,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(835,34,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(836,34,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(837,34,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(838,34,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(839,34,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(840,34,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(841,34,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(842,34,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(843,34,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(844,35,'2027-01-09','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(845,35,'2027-01-09','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(846,35,'2027-01-08','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(847,35,'2027-01-08','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(848,35,'2027-01-07','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(849,35,'2027-01-07','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(850,35,'2027-01-06','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(851,35,'2027-01-06','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(852,35,'2027-01-05','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(853,35,'2027-01-05','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(854,35,'2027-01-04','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(855,35,'2027-01-04','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(856,35,'2027-01-03','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(857,35,'2027-01-03','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(858,35,'2027-01-02','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(859,35,'2027-01-02','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(860,35,'2027-01-01','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(861,35,'2027-01-01','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(862,35,'2026-12-31','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(863,35,'2026-12-31','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(864,35,'2026-12-30','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(865,35,'2026-12-30','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(866,35,'2026-12-29','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(867,35,'2026-12-29','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(868,35,'2026-12-28','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(869,35,'2026-12-28','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(870,35,'2026-12-27','AM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(871,35,'2026-12-27','PM',4,4,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `doctor_schedule` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `family_member`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `family_member` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `owner_user_id` bigint NOT NULL,
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `relation` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `birth_year` int DEFAULT NULL,
  `gender` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `allergy_json` varchar(2000) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '[]',
  `chronic_json` varchar(2000) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '[]',
  `medication_json` varchar(2000) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '[]',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_family_owner` (`owner_user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=1003 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='家庭成员 / 代管档案';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `family_member` WRITE;
/*!40000 ALTER TABLE `family_member` DISABLE KEYS */;
INSERT INTO `family_member` VALUES (1001,1,'母亲（演示）','母亲',1952,'FEMALE','[\"磺胺类\"]','[\"高血压\",\"骨质疏松\"]','[\"氨氯地平片\",\"碳酸钙D3\"]','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1002,1,'女儿（演示）','女儿',2014,'FEMALE','[]','[]','[]','2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `family_member` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `follow_up_feedback`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `follow_up_feedback` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `plan_id` bigint NOT NULL,
  `patient_user_id` bigint NOT NULL,
  `doctor_user_id` bigint NOT NULL,
  `member_id` bigint DEFAULT NULL,
  `symptom_change` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'BETTER / SAME / WORSE',
  `symptom_note` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `medication_adherence` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `medication_note` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `rechecked` tinyint(1) NOT NULL DEFAULT '0',
  `rechecked_date` date DEFAULT NULL,
  `metric_snapshot` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `note` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_followup_feedback_plan` (`plan_id`,`created_at`),
  KEY `idx_followup_feedback_doctor` (`doctor_user_id`,`patient_user_id`,`created_at`)
) ENGINE=InnoDB AUTO_INCREMENT=1303 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='随访反馈';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `follow_up_feedback` WRITE;
/*!40000 ALTER TABLE `follow_up_feedback` DISABLE KEYS */;
INSERT INTO `follow_up_feedback` VALUES (1301,1301,1,3,NULL,'WORSE','偶尔晨起头晕','OCCASIONAL_MISSED','有两天忘记晚上服药',0,NULL,'2026-12-24 血压 128.0/82.0 mmHg；2026-12-25 空腹血糖 6.8 mmol/L','睡眠较差，想咨询是否需要调整服药时间','2026-12-26 01:03:09',0),(1302,1303,1,3,NULL,'BETTER','复诊后头晕减轻','REGULAR','按时服药',1,'2026-12-25','2026-12-20 血压 136.0/86.0 mmHg','已按医嘱复查','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `follow_up_feedback` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `follow_up_plan`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `follow_up_plan` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `doctor_user_id` bigint NOT NULL,
  `patient_user_id` bigint NOT NULL,
  `title` varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL,
  `content` varchar(2000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `due_date` date DEFAULT NULL,
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'ACTIVE',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_followup_doctor_patient` (`doctor_user_id`,`patient_user_id`),
  KEY `idx_followup_patient` (`patient_user_id`,`status`)
) ENGINE=InnoDB AUTO_INCREMENT=1304 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医生随访计划';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `follow_up_plan` WRITE;
/*!40000 ALTER TABLE `follow_up_plan` DISABLE KEYS */;
INSERT INTO `follow_up_plan` VALUES (1301,3,1,'高血压 1 周随访','每天早晚测量血压并记录；如出现头痛、胸闷请及时就诊。','2027-01-05','ACTIVE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1302,3,1,'血糖与用药依从性随访','继续记录空腹血糖，按时服用二甲双胍，下次复诊前整理好记录。','2027-01-08','ACTIVE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1303,3,1,'复诊后一周随访','反馈血压和用药情况，已完成。','2026-12-19','DONE','2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `follow_up_plan` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `guidance_rule`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `guidance_rule` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `rule_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'RED_FLAG / DEPARTMENT / SAFETY',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '规则编码',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '规则名称',
  `pattern` text COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '换行分隔的 Java 正则表达式',
  `departments` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '科室规则：推荐科室，逗号分隔',
  `action` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '安全规则：rewritten/blocked/removed/flagged',
  `replacement` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '安全规则：改写后的文案',
  `content` varchar(2000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '红线指引 / 科室理由 / 安全规则说明',
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `sort_order` int NOT NULL DEFAULT '0',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_guidance_rule_type` (`rule_type`,`enabled`,`sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='导诊规则配置';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `guidance_rule` WRITE;
/*!40000 ALTER TABLE `guidance_rule` DISABLE KEYS */;
/*!40000 ALTER TABLE `guidance_rule` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `his_push_batch`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `his_push_batch` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `batch_id` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL,
  `push_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PLACES',
  `item_count` int NOT NULL DEFAULT '0',
  `applied_count` int NOT NULL DEFAULT '0',
  `result` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'APPLIED',
  `message` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_push_batch` (`hospital_code`,`batch_id`)
) ENGINE=InnoDB AUTO_INCREMENT=1903 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院方推送的幂等记录';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `his_push_batch` WRITE;
/*!40000 ALTER TABLE `his_push_batch` DISABLE KEYS */;
INSERT INTO `his_push_batch` VALUES (1901,'Z2-JFL','DEMO-PUSH-001','PLACES',16,16,'APPLIED','解放路院区院内地点增量推送成功','2026-12-26 01:03:09'),(1902,'Z2-BJ','DEMO-PUSH-002','PLACES',8,0,'FAILED','仿真院方返回 500，等待重试','2026-12-26 01:03:09');
/*!40000 ALTER TABLE `his_push_batch` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `hospital`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `hospital` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '对外标识，跨表引用只用它',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL,
  `level` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '三甲 / 二甲',
  `city` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `adapter_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'MOCK' COMMENT 'MOCK / HL7 / FHIR',
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_hospital_code` (`hospital_code`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院区。外部系统，不建外键';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `hospital` WRITE;
/*!40000 ALTER TABLE `hospital` DISABLE KEYS */;
INSERT INTO `hospital` VALUES (1,'Z2-JFL','浙江大学医学院附属第二医院（解放路院区）（演示）','三甲','杭州','DEMO',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'Z2-BJ','浙江大学医学院附属第二医院（滨江院区）（演示）','三甲','杭州','DEMO',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `hospital` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `hospital_credential`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `hospital_credential` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `app_key` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `app_secret` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL,
  `label` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `contact` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `last_used_at` timestamp NULL DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_credential_appkey` (`app_key`),
  KEY `idx_credential_hospital` (`hospital_code`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院方接入凭据';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `hospital_credential` WRITE;
/*!40000 ALTER TABLE `hospital_credential` DISABLE KEYS */;
INSERT INTO `hospital_credential` VALUES (1,'Z2-JFL','z2jfl-demo-key','z2jfl-demo-secret-please-rotate-in-production','DEMO','信息科 0571-87783777',1,NULL,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'Z2-BJ','z2bj-demo-key','z2bj-demo-secret-please-rotate-in-production','DEMO','滨江院区信息科 0571-87780000',1,NULL,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `hospital_credential` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `hospital_place`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `hospital_place` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '院区标识',
  `place_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'REGISTER/LAB/CLINIC/EXAM/PHARMACY/CASHIER/REPORT/OTHER',
  `department` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '为 NULL 表示与科室无关',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL,
  `building` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `floor` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `directions` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '口语化指引，不是坐标',
  `open_hours` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `est_minutes` int DEFAULT NULL COMMENT '处理时长（分钟）',
  `sort_order` int NOT NULL DEFAULT '100',
  `data_quality` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SAMPLE' COMMENT 'REAL 院方提供 / SAMPLE 示意',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_place_lookup` (`hospital_code`,`place_type`,`department`)
) ENGINE=InnoDB AUTO_INCREMENT=29 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院内地点。data_quality 区分院方真实数据与演示示意数据';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `hospital_place` WRITE;
/*!40000 ALTER TABLE `hospital_place` DISABLE KEYS */;
INSERT INTO `hospital_place` VALUES (1,'Z2-JFL','REGISTER',NULL,'一站式综合服务中心（挂号 / 收费 / 医保审核 / 检查预约）','10号楼（名医馆）','1F','10号楼1楼设有综合服务中心，任一窗口可办理门诊相关医事服务（咨询、挂号收费、医保审核、医疗证明盖章、检查预约）。','门诊时间 7:00-17:00',15,10,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'Z2-JFL','PHARMACY',NULL,'门诊药房','9号楼','1F','门诊药房位于9号楼1楼。先完成缴费，再凭取药单取药。','门诊时间 7:00-17:00',20,80,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,'Z2-JFL','LAB',NULL,'检验抽血 / 超声 / 心电图','10号楼（名医馆）','4F','10号楼4楼设检验抽血、超声诊断、心脏超声、心电图；常规检查不出楼即可完成。','门诊时间 7:00-17:00',30,20,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,'Z2-JFL','EXAM',NULL,'CT / 核磁共振','10号楼（名医馆）','2F','10号楼2楼设CT、核磁共振等检查。','门诊时间 7:00-17:00',40,40,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,'Z2-JFL','EXAM',NULL,'X线摄影','3号楼（B）','1F','X线摄影位于3号楼(B)1楼。','门诊时间 7:00-17:00',20,41,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,'Z2-JFL','EXAM',NULL,'内镜预约处','9号楼','3F','内镜预约位于9号楼3楼，需先预约再按约定时间前往。','门诊时间 7:00-17:00',30,42,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(7,'Z2-JFL','CLINIC','内分泌科','糖尿病中心','7号楼','2F','糖尿病中心位于7号楼2楼（解放路78号院区一侧）。','门诊时间 7:00-17:00',60,50,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(8,'Z2-JFL','CLINIC',NULL,'疼痛门诊','9号楼','4F','疼痛门诊位于9号楼4楼。','门诊时间 7:00-17:00',60,51,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(9,'Z2-JFL','CASHIER',NULL,'收费窗口（一站式综合服务中心内）','10号楼（名医馆）','1F','挂号、收费、医保审核在同一层，任一窗口可办理；自助机也可缴费。具体窗口以现场叫号为准。','门诊时间 7:00-17:00',10,70,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(10,'Z2-JFL','REPORT',NULL,'自助报告打印机 / 报告查询','10号楼（名医馆）','1F','血常规、生化类报告一般当天可打印；影像类报告见报告单上注明的领取时间。','门诊时间 7:00-17:00',10,60,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(11,'Z2-JFL','EXAM','心血管内科','平板运动试验','9号楼','5F','平板运动试验位于9号楼5楼。','门诊时间 7:00-17:00',40,43,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(12,'Z2-JFL','CLINIC',NULL,'名医门诊诊间','10号楼（名医馆）','5F-7F','名医门诊诊间位于10号楼5至7楼；保健名医的门诊大多安排在此。','门诊时间 7:00-17:00',60,52,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(13,'Z2-JFL','EXAM',NULL,'骨髓室','9号楼','11F','骨髓室位于9号楼11楼。','门诊时间 7:00-17:00',30,44,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(14,'Z2-JFL','PHARMACY',NULL,'急诊药房','8号楼','2F','急诊药房位于8号楼2楼，24小时服务急诊患者。','全天',15,81,'REAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(15,'Z2-JFL','REGISTER',NULL,'门诊挂号（9号楼）','9号楼','待确认','本院的门诊挂号与收费分散在多栋楼，9号楼设门诊挂号与收费窗口；具体楼层请以现场指示牌为准。','门诊时间 7:00-17:00',15,11,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(16,'Z2-BJ','REGISTER',NULL,'门诊大厅（挂号 / 收费 / 医保审核）','门诊楼','1F','滨江院区楼栋与楼层为示意数据，请以现场指示牌为准。挂号、收费、医保审核在门诊大厅同一层办理。','门诊时间 8:00-17:00',15,10,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(17,'Z2-BJ','LAB',NULL,'检验科采血窗口','门诊楼','2F','空腹抽血请先到采血窗口取号。具体位置以现场指示牌为准。','门诊时间 7:30-17:00',20,20,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(18,'Z2-BJ','CLINIC','骨科','骨科诊区','门诊楼','3F','骨科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,30,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(19,'Z2-BJ','CLINIC','心血管内科','心血管内科诊区','门诊楼','3F','心血管内科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,31,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(20,'Z2-BJ','CLINIC','消化内科','消化内科诊区','门诊楼','3F','消化内科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,32,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(21,'Z2-BJ','CLINIC','神经内科','神经内科诊区','门诊楼','4F','神经内科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,33,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(22,'Z2-BJ','CLINIC','内分泌科','内分泌科诊区','门诊楼','4F','内分泌科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,34,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(23,'Z2-BJ','CLINIC','全科医学科','全科医学科诊区','门诊楼','2F','全科医学科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,35,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(24,'Z2-BJ','EXAM',NULL,'影像中心（CT / 磁共振 / X 线）','医技楼','1F','影像检查位置为示意数据，请以现场指示牌为准。部分项目需要提前预约。','门诊时间 8:00-17:00',30,40,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(25,'Z2-BJ','EXAM',NULL,'超声与心电图室','医技楼','2F','超声、心电图位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',20,41,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(26,'Z2-BJ','REPORT',NULL,'自助报告打印机 / 报告查询台','门诊楼','1F','多数检查报告可在自助机打印，位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',10,60,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(27,'Z2-BJ','CASHIER',NULL,'收费窗口','门诊楼','1F','门诊大厅设收费窗口与自助机。位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',10,70,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(28,'Z2-BJ','PHARMACY',NULL,'门诊药房','门诊楼','1F','门诊药房位置为示意数据。先完成缴费，再凭取药单取药。','门诊时间 8:00-17:00',20,80,'SAMPLE','2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `hospital_place` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `knowledge_doc`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `knowledge_doc` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `title` varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL,
  `doc_type` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'NOTICE' COMMENT 'NOTICE / DEPARTMENT_INTRO / EXAM_GUIDE / MEDICATION_GUIDE',
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '院区编码，为空表示全院通用',
  `department` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '科室名称，为空表示不限定科室',
  `content` text COLLATE utf8mb4_unicode_ci NOT NULL,
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / DRAFT / EXPIRED',
  `effective_from` date DEFAULT NULL,
  `expire_at` date DEFAULT NULL,
  `chunk_count` int NOT NULL DEFAULT '1',
  `indexed_at` timestamp NULL DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_kb_scope` (`status`,`hospital_code`,`department`),
  KEY `idx_kb_type` (`doc_type`,`status`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院方知识库文档';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `knowledge_doc` WRITE;
/*!40000 ALTER TABLE `knowledge_doc` DISABLE KEYS */;
INSERT INTO `knowledge_doc` VALUES (1,'解放路院区空腹抽血须知','NOTICE','Z2-JFL',NULL,'空腹抽血项目（如空腹血糖、肝功能、血脂检查）需在检查前 8 至 12 小时内禁食，可少量饮用白开水，避免饮用咖啡、浓茶、牛奶及含糖饮料。\n\n解放路院区常规检验抽血位于 10 号楼（名医馆）4 楼检验抽血窗口，建议于门诊时间 7:00 至 10:00 前往取号排队，慢病常规晨间口服药是否随水服用请遵医嘱。','ACTIVE','2026-01-01',NULL,2,'2026-11-14 00:00:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'内分泌科就诊指南','DEPARTMENT_INTRO',NULL,'内分泌科','内分泌科主要诊治糖尿病、甲状腺疾病、高尿酸血症与痛风、骨质疏松及垂体肾上腺相关代谢疾病。\n\n初诊或跨院复诊患者建议携带近 3 个月的空腹及餐后血糖记录、糖化血红蛋白（HbA1c）化验单、肝肾功能报告以及正在使用的降糖药物清单，以便医生评估调药方案。','ACTIVE','2026-01-01',NULL,2,'2026-11-14 00:00:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,'演示-高血压居家血压监测要点','EXAM_GUIDE','Z2-JFL','心血管内科','建议每天早晨起床后和晚上睡前各测量一次血压，测量前静坐 5 分钟，记录收缩压和舒张压。连续 7 天记录有助于医生评估血压控制情况。','ACTIVE','2026-01-01',NULL,2,'2026-12-20 00:00:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,'演示-糖尿病患者用药注意事项','MEDICATION_GUIDE','Z2-JFL','内分泌科','二甲双胍通常随餐或餐后服用以减少胃肠不适；如出现持续恶心、腹泻或低血糖症状，请及时联系医生，不要自行停药或加量。','ACTIVE','2026-01-01',NULL,2,'2026-12-20 00:00:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,'演示-慢性胃炎复诊与饮食建议','DISEASE','Z2-BJ','消化内科','慢性胃炎患者应规律饮食，减少辛辣、浓茶、咖啡和酒精刺激；如出现黑便、呕血、持续上腹痛或体重下降，应尽快复诊。','ACTIVE','2026-01-01',NULL,2,'2026-12-20 00:00:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,'演示-体检前空腹注意事项','NOTICE','Z2-BJ',NULL,'抽血检查前通常需要空腹 8-12 小时，可少量饮用白开水；高血压患者是否照常服药请提前咨询医生。','DRAFT','2026-01-01',NULL,1,'2026-12-20 00:00:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `knowledge_doc` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `medical_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `medical_record` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `member_id` bigint DEFAULT NULL COMMENT 'NULL=本人；非空=家庭成员 id',
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '跨院标识，非外键',
  `visit_date` date NOT NULL,
  `department` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `diagnosis_brief` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '脱敏后的诊断摘要',
  `ocr_text` text COLLATE utf8mb4_unicode_ci COMMENT '脱敏后文本；原文不落库',
  `file_name` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `file_size` bigint DEFAULT NULL,
  `source` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'UPLOAD' COMMENT 'UPLOAD / MANUAL',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_record_user_date` (`user_id`,`visit_date`),
  KEY `idx_record_user_hospital` (`user_id`,`hospital_code`)
) ENGINE=InnoDB AUTO_INCREMENT=1904 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='就诊记录。ocr_text 是脱敏后的，不是原文';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `medical_record` WRITE;
/*!40000 ALTER TABLE `medical_record` DISABLE KEYS */;
INSERT INTO `medical_record` VALUES (1,1,NULL,'Z2-JFL','2026-09-12','内分泌科','2型糖尿病，血糖控制欠佳','空腹血糖 8.4 mmol/L，糖化血红蛋白 7.8%。建议调整饮食结构，三个月后复查糖化血红蛋白。','化验单-20260912.pdf',184320,'UPLOAD','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,1,NULL,'Z2-BJ','2026-10-20','内分泌科','2型糖尿病复诊','空腹血糖 7.9 mmol/L。患者自述近期在外院已查过血糖，本次未重复开具糖化血红蛋白。','门诊病历-20261020.pdf',102400,'UPLOAD','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,1,NULL,'Z2-JFL','2026-11-02','心血管内科','原发性高血压 2 级','血压 158/96 mmHg。建议低盐饮食，继续监测，两周后复查。','门诊病历-20261102.pdf',88064,'MANUAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,1,NULL,'Z2-JFL','2026-11-10','内分泌科','2型糖尿病，原发性高血压','血压 152/94 mmHg，空腹血糖 7.6 mmol/L。\n处方：\n二甲双胍缓释片 0.5g 每日2次 餐后\n氨氯地平片 5mg 每日1次 晨起\n阿司匹林肠溶片 100mg qd 餐后\n建议继续监测血压血糖，三个月后复查。','门诊病历-20261110.pdf',96256,'MANUAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,1,NULL,'Z2-JFL','2026-10-08','呼吸内科','体检胸片','检查名称：胸部正位片\nX线所见：两肺纹理清晰，未见明显实质性病变。心影大小形态在正常范围。双侧肺门不大。双侧膈面光滑，肋膈角锐利。\nX线诊断：心肺未见明显异常。','胸部正位片-20261008.pdf',524288,'UPLOAD','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,1,NULL,'Z2-JFL','2026-09-28','消化内科','腹部超声筛查','检查名称：腹部彩超\n超声所见：肝脏大小形态正常，实质回声均匀，肝内血管走行清晰。胆囊大小正常，壁光滑，腔内未见明显异常回声。胰腺显示清晰。脾脏不大。双肾大小形态正常，皮髓质分界清。\n超声提示：肝、胆、胰、脾、双肾未见明显异常。','腹部彩超-20260928.pdf',614400,'UPLOAD','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(7,1,NULL,'Z2-BJ','2026-10-15','呼吸内科','肺部结节复查','检查名称：胸部 CT 平扫\n检查所见：双侧胸廓对称。双肺见散在少许条索影，边界清。右肺上叶见一磨玻璃结节，直径约 4mm。纵隔居中，未见肿大淋巴结。心影不大。双侧胸腔未见积液。\n检查结论：1. 右肺上叶磨玻璃结节（约 4mm），建议 6-12 个月复查；2. 双肺少许陈旧性条索影。','胸部CT-20261015.pdf',2097152,'UPLOAD','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(8,1,NULL,'Z2-JFL','2026-10-22','消化内科','上腹不适待查','检查名称：胃镜\n内镜所见：食管黏膜光滑。贲门开闭好。胃底胃体黏膜光滑，未见溃疡。胃窦黏膜充血水肿，散在糜烂。幽门圆，开闭好。十二指肠球部及降段未见异常。\n内镜诊断：慢性非萎缩性胃炎伴糜烂。','胃镜-20261022.pdf',786432,'UPLOAD','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(9,1,NULL,'Z2-BJ','2026-11-05','心血管内科','高血压靶器官评估','检查名称：颈动脉彩超\n超声所见：双侧颈总动脉内中膜略增厚，右侧厚约 1.1mm。右侧颈动脉分叉处见强回声斑块，大小约 3.2×1.8mm，管腔未见明显狭窄。\n超声提示：双侧颈动脉内中膜增厚伴右侧斑块形成。','颈动脉彩超-20261105.pdf',552960,'UPLOAD','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(10,1,NULL,'Z2-JFL','2026-11-05','心血管内科','高血压常规检查','检查名称：十二导联心电图\n心电图特征：窦性心律，心率 72 次/分。PR 间期 160ms，QRS 时限 96ms，QT/QTc 400/420ms。ST 段无明显偏移。T 波直立。\n心电图诊断：窦性心律，大致正常心电图。','心电图-20261105.pdf',307200,'UPLOAD','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1901,1,NULL,'Z2-JFL','2026-12-20','心血管内科','原发性高血压复诊','血压 132/84 mmHg。继续当前降压方案，建议低盐饮食，每日晨起自测血压并记录。','演示病历-20261220-心血管内科.pdf',65536,'MANUAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1902,1,NULL,'Z2-BJ','2026-12-18','内分泌科','2型糖尿病复查','空腹血糖 6.8 mmol/L，糖化血红蛋白 6.9%。继续饮食控制与二甲双胍治疗，3 个月后复查。','演示病历-20261218-内分泌科.pdf',73728,'UPLOAD','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1903,1,1001,'Z2-JFL','2026-12-12','心血管内科','母亲血压控制评估','血压 145/92 mmHg，建议调整氨氯地平服用时间并加强家庭血压监测。','演示病历-20261212-母亲.pdf',61440,'MANUAL','2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `medical_record` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `medication_plan`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `medication_plan` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `member_id` bigint DEFAULT NULL COMMENT 'NULL=本人；非空=家庭成员 id',
  `drug_name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL,
  `dose` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `times` varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'HH:mm 逗号分隔',
  `start_date` date DEFAULT NULL,
  `end_date` date DEFAULT NULL,
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_med_plan_user` (`user_id`,`enabled`)
) ENGINE=InnoDB AUTO_INCREMENT=1205 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者用药计划（每日服药提醒）';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `medication_plan` WRITE;
/*!40000 ALTER TABLE `medication_plan` DISABLE KEYS */;
INSERT INTO `medication_plan` VALUES (1201,1,NULL,'二甲双胍缓释片','0.5g','08:00,20:00','2026-12-01','2027-06-30',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1202,1,NULL,'氨氯地平片','5mg','07:30','2026-12-01','2027-06-30',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1203,1,NULL,'阿司匹林肠溶片','100mg','12:30','2026-11-01','2026-12-31',0,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1204,1,1001,'硝苯地平控释片','30mg','08:00','2026-12-05','2027-03-31',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `medication_plan` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `medicine`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `medicine` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL,
  `category` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `spec` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `stock` int NOT NULL DEFAULT '0',
  `price` decimal(10,2) NOT NULL DEFAULT '0.00',
  `usage_count` int NOT NULL DEFAULT '0',
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_medicine_hospital` (`hospital_code`,`category`)
) ENGINE=InnoDB AUTO_INCREMENT=1811 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='药品库存与使用统计';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `medicine` WRITE;
/*!40000 ALTER TABLE `medicine` DISABLE KEYS */;
INSERT INTO `medicine` VALUES (1,'Z2-JFL','二甲双胍缓释片','降糖药','0.5g*30片',180,28.50,126,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'Z2-JFL','氨氯地平片','降压药','5mg*14片',240,19.80,98,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,'Z2-JFL','阿司匹林肠溶片','抗血小板药','100mg*30片',320,15.20,143,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,'Z2-JFL','奥美拉唑肠溶胶囊','消化系统用药','20mg*14粒',150,22.00,67,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,'Z2-BJ','二甲双胍缓释片','降糖药','0.5g*30片',120,28.50,74,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,'Z2-BJ','氨氯地平片','降压药','5mg*14片',140,19.80,61,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(7,'Z2-BJ','布洛芬缓释胶囊','解热镇痛药','0.3g*20粒',200,17.50,58,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(8,'Z2-BJ','阿莫西林胶囊','抗菌药','0.25g*24粒',90,14.80,45,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1801,'Z2-JFL','硝苯地平控释片','降压药','30mg*14片',160,32.00,112,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1802,'Z2-JFL','阿托伐他汀钙片','调脂药','20mg*14片',210,39.50,88,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1803,'Z2-JFL','氯雷他定片','抗过敏药','10mg*10片',300,9.80,76,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1804,'Z2-JFL','蒙脱石散','消化系统用药','3g*10袋',180,16.50,64,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1805,'Z2-JFL','碳酸钙D3片','骨科用药','600mg*60片',140,42.00,43,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1806,'Z2-BJ','阿托伐他汀钙片','调脂药','20mg*14片',150,39.50,57,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1807,'Z2-BJ','氯雷他定片','抗过敏药','10mg*10片',260,9.80,49,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1808,'Z2-BJ','头孢克肟胶囊','抗菌药','0.1g*12粒',80,24.00,31,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1809,'Z2-JFL','连花清瘟胶囊','中成药','0.35g*24粒',220,14.50,69,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1810,'Z2-BJ','蒙脱石散','消化系统用药','3g*10袋',120,16.50,28,1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `medicine` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `patient_binding`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `patient_binding` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL COMMENT '我方患者ID',
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '绑定到哪个院区',
  `match_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '院方调阅时携带的匹配码',
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_binding_code` (`match_code`),
  KEY `idx_binding_hospital` (`hospital_code`,`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者与院方绑定关系';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `patient_binding` WRITE;
/*!40000 ALTER TABLE `patient_binding` DISABLE KEYS */;
INSERT INTO `patient_binding` VALUES (1,1,'Z2-JFL','DEMO2026',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,4,'Z2-JFL','PAT-2026-02',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,5,'Z2-BJ','PAT-2026-03',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `patient_binding` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `patient_profile`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `patient_profile` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `birth_year` int DEFAULT NULL COMMENT '只存年份',
  `gender` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `allergy_json` varchar(2000) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '[]',
  `chronic_json` varchar(2000) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '[]',
  `medication_json` varchar(2000) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '[]',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_profile_user` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者档案。过敏与慢病用 JSON，永远整份读写';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `patient_profile` WRITE;
/*!40000 ALTER TABLE `patient_profile` DISABLE KEYS */;
INSERT INTO `patient_profile` VALUES (1,1,1965,'MALE','[\"青霉素\"]','[\"高血压\",\"2型糖尿病\"]','[\"阿司匹林肠溶片\",\"二甲双胍\",\"氨氯地平\"]','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,4,1978,'FEMALE','[]','[\"高脂血症\"]','[\"阿托伐他汀钙片\"]','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,5,1990,'MALE','[\"头孢类\"]','[\"过敏性鼻炎\"]','[\"氯雷他定片\"]','2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `patient_profile` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `reminder_task`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `reminder_task` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `member_id` bigint DEFAULT NULL COMMENT 'NULL=本人；非空=家庭成员 id',
  `ref_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'BOOKING / RECORD / PLAN',
  `ref_id` bigint DEFAULT NULL COMMENT '可能为空，表示不挂具体单据',
  `title` varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL,
  `detail` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `reason` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '为什么提醒（可解释性）',
  `dedupe_key` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `due_at` datetime NOT NULL,
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING',
  `sent_at` timestamp NULL DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_reminder_dedupe` (`user_id`,`dedupe_key`),
  KEY `idx_reminder_due` (`status`,`due_at`),
  KEY `idx_reminder_user` (`user_id`,`due_at`)
) ENGINE=InnoDB AUTO_INCREMENT=1006 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='提醒任务。reason 字段是这张表的灵魂';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `reminder_task` WRITE;
/*!40000 ALTER TABLE `reminder_task` DISABLE KEYS */;
INSERT INTO `reminder_task` VALUES (1,1,NULL,'BOOKING',1,'明天早上空腹抽血，今晚 22 点后禁食','内分泌科复诊需要空腹血糖，请从今晚 22 点后停止进食，可少量饮水。','距就诊还有 24 小时，且该科室开具了空腹抽血项目',NULL,'2026-11-14 00:30:00','PENDING',NULL,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1001,1,NULL,'BOOKING',2105,'今天上午心血管内科复诊','请携带既往病历、正在服用的药物清单和血压记录。','距就诊不足 24 小时，心血管内科复诊','DEMO-DATA|BOOKING|2105','2026-12-26 08:00:00','PENDING',NULL,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1002,1,NULL,'BOOKING',2101,'12 月 28 日内分泌科复查，抽血前需空腹','请在检查前 8-12 小时禁食，可少量饮用白开水。','距就诊还有 48 小时，内分泌科需要空腹抽血','DEMO-DATA|BOOKING|2101','2026-12-27 20:00:00','PENDING',NULL,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1003,1,NULL,'RECORD',NULL,'血压连续偏高，请复测并记录','最近两次自测血压 136/86、128/82 mmHg，建议继续晨起测量。','慢病随访规则：连续自测血压偏高','DEMO-DATA|RECORD|BP','2026-12-27 09:00:00','PENDING',NULL,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1004,1,NULL,'PLAN',1201,'该服药了：二甲双胍缓释片','剂量 0.5g，按计划 20:00 随餐服用。','用药计划：每日 20:00','DEMO-DATA|PLAN|1201','2026-12-26 20:00:00','PENDING',NULL,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(1005,1,NULL,'RECORD',NULL,'已完成：空腹血糖复查提醒','2026-12-25 已完成空腹血糖自测。','复查周期到期提醒（已处理）','DEMO-DATA|RECORD|DONE','2026-12-25 09:00:00','DONE',NULL,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `reminder_task` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `self_metric`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `self_metric` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `member_id` bigint DEFAULT NULL COMMENT 'NULL=本人；非空=家庭成员 id',
  `metric_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'BP / GLUCOSE / WEIGHT / TEMP',
  `value1` double NOT NULL,
  `value2` double DEFAULT NULL,
  `unit` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `measured_at` date NOT NULL,
  `note` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_self_metric_user` (`user_id`,`member_id`,`measured_at`)
) ENGINE=InnoDB AUTO_INCREMENT=1110 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者自测指标（血压/血糖/体重/体温）';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `self_metric` WRITE;
/*!40000 ALTER TABLE `self_metric` DISABLE KEYS */;
INSERT INTO `self_metric` VALUES (1101,1,NULL,'BP',136,86,'mmHg','2026-12-20','演示-晨起','2026-12-26 01:03:09',0),(1102,1,NULL,'BP',128,82,'mmHg','2026-12-24','演示-晨起','2026-12-26 01:03:09',0),(1103,1,NULL,'GLUCOSE',6.8,NULL,'mmol/L','2026-12-25','演示-空腹','2026-12-26 01:03:09',0),(1104,1,NULL,'WEIGHT',72.5,NULL,'kg','2026-12-23','演示-晨起','2026-12-26 01:03:09',0),(1105,1,NULL,'TEMP',36.6,NULL,'℃','2026-12-26','演示-正常','2026-12-26 01:03:09',0),(1106,1,1001,'BP',145,92,'mmHg','2026-12-22','演示-母亲','2026-12-26 01:03:09',0),(1107,1,1001,'GLUCOSE',7.4,NULL,'mmol/L','2026-12-24','演示-母亲空腹','2026-12-26 01:03:09',0),(1108,1,1002,'TEMP',37.8,NULL,'℃','2026-12-25','演示-女儿低热','2026-12-26 01:03:09',0),(1109,1,1002,'WEIGHT',38.2,NULL,'kg','2026-12-25','演示-女儿','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `self_metric` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `shared_resource`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `shared_resource` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `title` varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL,
  `resource_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'GUIDE',
  `description` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `url` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_resource_hospital` (`hospital_code`,`enabled`)
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院内资源共享';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `shared_resource` WRITE;
/*!40000 ALTER TABLE `shared_resource` DISABLE KEYS */;
INSERT INTO `shared_resource` VALUES (1,'Z2-JFL','门诊就医流程指南','GUIDE','从挂号、签到、就诊到取药的全流程说明。','/notices',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'Z2-JFL','空腹抽血注意事项','GUIDE','抽血前禁食时间与饮水要求。','/services',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,'Z2-JFL','糖尿病饮食宣教手册','EDUCATION','常见主食升糖指数与三餐搭配建议。','/services',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,'Z2-BJ','院内楼层导览图','GUIDE','门诊楼各楼层科室与检查地点分布。','/visit',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,'Z2-BJ','慢病随访登记说明','GUIDE','高血压、糖尿病患者随访登记流程。','/services',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,'Z2-JFL','演示-高血压家庭血压监测指南','EDUCATION','教你在家正确测量血压并记录。','/services',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(7,'Z2-JFL','演示-糖尿病饮食搭配手册','EDUCATION','一日三餐升糖指数与份量示例。','/services',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(8,'Z2-JFL','演示-门诊预约与签到流程','GUIDE','从预约到签到的完整步骤。','/notices',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(9,'Z2-BJ','演示-院内检查楼层导览','GUIDE','检验、影像、心电检查位置说明。','/visit',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(10,'Z2-BJ','演示-慢病随访登记说明','GUIDE','高血压、糖尿病患者随访登记流程。','/services',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `shared_resource` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `sys_admin_hospital`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_admin_hospital` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `admin_user_id` bigint NOT NULL COMMENT '管理员 user_id',
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '允许管理的院区编码',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_admin_hospital` (`admin_user_id`,`hospital_code`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='管理员与院区的范围绑定';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `sys_admin_hospital` WRITE;
/*!40000 ALTER TABLE `sys_admin_hospital` DISABLE KEYS */;
INSERT INTO `sys_admin_hospital` VALUES (1,7,'Z2-BJ','2026-12-26 01:03:09');
/*!40000 ALTER TABLE `sys_admin_hospital` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `sys_notice`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_notice` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `title` varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'NULL=全院公告；非空=仅该院区患者可见',
  `content` text COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '正文，课设阶段按纯文本渲染',
  `level` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'INFO' COMMENT 'INFO 通知 / WARN 提醒 / URGENT 紧急',
  `pinned` tinyint(1) NOT NULL DEFAULT '0' COMMENT '置顶；排序优先于发布时间',
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'DRAFT' COMMENT 'PUBLISHED / DRAFT',
  `published_at` datetime DEFAULT NULL COMMENT 'null 表示尚未发布',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_notice_published` (`status`,`published_at`),
  KEY `idx_notice_hospital` (`hospital_code`,`status`,`published_at`)
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统公告。草稿只对管理端可见';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `sys_notice` WRITE;
/*!40000 ALTER TABLE `sys_notice` DISABLE KEYS */;
INSERT INTO `sys_notice` VALUES (1,'门诊时间调整：11 月 25 日起周六门诊 8:00-12:00',NULL,'为方便上班族就诊，自 11 月 25 日起，周六门诊时间调整为 8:00-12:00。请提前在预约页面选择对应时段，并按预约时间到院。','INFO',0,'PUBLISHED','2026-11-18 09:00:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'流感高发期，发热患者请先到发热门诊分诊',NULL,'近期流感就诊人数明显增加。如有发热、咳嗽等症状，请先到发热门诊分诊，不要直接前往普通门诊候诊区，以免交叉感染。','WARN',1,'PUBLISHED','2026-11-20 08:00:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,'【草稿】12 月大型义诊活动安排',NULL,'草稿：活动时间、地点与参与科室尚未最终确定，请勿对外发布。','INFO',0,'DRAFT',NULL,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,'演示-解放路院区周末义诊通知','Z2-JFL','本周六上午在门诊楼 1 楼举办高血压与糖尿病义诊，欢迎携带既往检查资料参加。','INFO',0,'PUBLISHED','2026-12-22 09:00:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,'演示-滨江院区门诊电梯检修提醒','Z2-BJ','滨江院区门诊楼 2 号电梯本周六上午检修，请优先使用 1 号电梯或楼梯前往各诊区。','WARN',1,'PUBLISHED','2026-12-23 08:00:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,'演示-冬季呼吸道疾病防护提示',NULL,'近期流感高发，请佩戴口罩、勤洗手；如有发热咳嗽请先到发热门诊分诊。','INFO',0,'PUBLISHED','2026-12-24 08:30:00','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(7,'演示-系统维护公告',NULL,'平台将于本周日 02:00-03:00 进行例行维护，期间可能短暂无法访问。','URGENT',0,'DRAFT',NULL,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `sys_notice` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `sys_role`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_role` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `description` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `permissions` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_code` (`code`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色与权限配置';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `sys_role` WRITE;
/*!40000 ALTER TABLE `sys_role` DISABLE KEYS */;
INSERT INTO `sys_role` VALUES (1,'PATIENT','患者','患者端用户：预约、问诊、病历、评价、在线咨询','patient:profile,patient:booking,patient:chat,patient:record,patient:evaluation,patient:consult,service:read',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'DOCTOR','医生','医生工作台：患者信息、在线咨询、智能辅助诊断、预问诊摘要','doctor:patients,doctor:record,doctor:consult,doctor:ai,doctor:brief',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,'ADMIN','管理员','管理后台：用户角色权限、院区科室医生、内容与统计、公共服务','*',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `sys_role` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `sys_user`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_user` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `username` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '登录名，手机号即登录名',
  `display_name` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '展示名（注册填的姓名），不做身份核验',
  `password_hash` varchar(100) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'bcrypt，绝不明文',
  `recovery_hash` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '恢复码，也是 bcrypt',
  `role` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PATIENT',
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_username` (`username`)
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='认证主体。手机号即登录名；不收身份证、不做真实身份核验';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `sys_user` WRITE;
/*!40000 ALTER TABLE `sys_user` DISABLE KEYS */;
INSERT INTO `sys_user` VALUES (1,'demo',NULL,'$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG',NULL,'PATIENT',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'admin','院方管理员','$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG',NULL,'ADMIN',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,'doctor','王医生','$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG',NULL,'DOCTOR',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,'patient2','李阿姨','$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG',NULL,'PATIENT',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,'patient3','张先生','$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG',NULL,'PATIENT',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,'doctor2','赵医生','$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG',NULL,'DOCTOR',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0),(7,'admin2','滨江院区管理员','$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG',NULL,'ADMIN',1,'2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `sys_user` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `visit_evaluation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `visit_evaluation` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `booking_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `doctor_id` bigint DEFAULT NULL,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `department` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `rating` int NOT NULL,
  `content` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_eval_booking` (`booking_id`),
  KEY `idx_eval_doctor` (`doctor_id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者就医评价';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `visit_evaluation` WRITE;
/*!40000 ALTER TABLE `visit_evaluation` DISABLE KEYS */;
INSERT INTO `visit_evaluation` VALUES (1,1,1,NULL,'Z2-JFL','内分泌科',5,'医生讲解清楚，候诊时间可接受。','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,2103,1,1,'Z2-JFL','心血管内科',5,'复诊流程顺畅，医生对用药调整解释得很清楚。','2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `visit_evaluation` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `visit_step_progress`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `visit_step_progress` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL COMMENT '归属患者；查询必须带，防越权',
  `booking_id` bigint NOT NULL COMMENT '哪一张预约单的进度',
  `nav_key` varchar(96) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '阶段编码或 阶段:科室',
  `state` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'DONE / SKIPPED',
  `done_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_visit_step` (`user_id`,`booking_id`,`nav_key`),
  KEY `idx_visit_step_booking` (`booking_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='就诊流程进度';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `visit_step_progress` WRITE;
/*!40000 ALTER TABLE `visit_step_progress` DISABLE KEYS */;
/*!40000 ALTER TABLE `visit_step_progress` ENABLE KEYS */;
UNLOCK TABLES;
DROP TABLE IF EXISTS `weekly_report`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `weekly_report` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `title` varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL,
  `week_start` date NOT NULL,
  `week_end` date NOT NULL,
  `content` text COLLATE utf8mb4_unicode_ci NOT NULL,
  `submitter` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'DRAFT',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_weekly_hospital` (`hospital_code`,`status`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医院周报';
/*!40101 SET character_set_client = @saved_cs_client */;

LOCK TABLES `weekly_report` WRITE;
/*!40000 ALTER TABLE `weekly_report` DISABLE KEYS */;
INSERT INTO `weekly_report` VALUES (1,'Z2-JFL','解放路院区第 50 周运营周报','2026-12-07','2026-12-13','本周门诊量稳步增长，心血管内科与内分泌科预约量居前；完成门诊导诊设备巡检。','院方管理员','PUBLISHED','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(2,'Z2-BJ','滨江院区第 50 周运营周报','2026-12-07','2026-12-13','本周骨科预约量上升，完成院内导航指示牌更新；下周计划开展慢病随访活动。','院方管理员','SUBMITTED','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(3,'Z2-JFL','演示-解放路院区第 51 周运营周报','2026-12-14','2026-12-20','本周门诊预约量上升，心血管内科和内分泌科复诊占比最高；完成冬季流感宣教。','院方管理员','PUBLISHED','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(4,'Z2-BJ','演示-滨江院区第 51 周运营周报','2026-12-14','2026-12-20','本周骨科与神经内科预约增长，完成自助机引导标识更新。','滨江院区管理员','PUBLISHED','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(5,'Z2-JFL','演示-解放路院区第 52 周运营周报','2026-12-21','2026-12-27','本周重点关注慢病随访完成率，准备下周义诊排班。','院方管理员','SUBMITTED','2026-12-26 01:03:09','2026-12-26 01:03:09',0),(6,'Z2-BJ','演示-滨江院区第 52 周运营周报','2026-12-21','2026-12-27','草稿：下周计划上线新的检查预约指引。','滨江院区管理员','DRAFT','2026-12-26 01:03:09','2026-12-26 01:03:09',0);
/*!40000 ALTER TABLE `weekly_report` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

