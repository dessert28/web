-- MySQL dump 10.13  Distrib 8.0.46, for Win64 (x86_64)
--
-- Host: localhost    Database: zhidao
-- ------------------------------------------------------
-- Server version	8.0.46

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

--
-- Current Database: `zhidao`
--

CREATE DATABASE /*!32312 IF NOT EXISTS*/ `zhidao` /*!40100 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci */ /*!80016 DEFAULT ENCRYPTION='N' */;

USE `zhidao`;

--
-- Table structure for table `access_audit`
--

DROP TABLE IF EXISTS `access_audit`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `access_audit` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL COMMENT '被查阅的患者',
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院方调阅审计日志';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `access_audit`
--

LOCK TABLES `access_audit` WRITE;
/*!40000 ALTER TABLE `access_audit` DISABLE KEYS */;
/*!40000 ALTER TABLE `access_audit` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `access_preference`
--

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
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者自动授权调阅偏好';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `access_preference`
--

LOCK TABLES `access_preference` WRITE;
/*!40000 ALTER TABLE `access_preference` DISABLE KEYS */;
INSERT INTO `access_preference` VALUES (1,1,1,'2026-12-03 05:45:37','2026-12-03 05:45:37');
/*!40000 ALTER TABLE `access_preference` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `booking_order`
--

DROP TABLE IF EXISTS `booking_order`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `booking_order` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `hospital_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `department` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `visit_time` datetime NOT NULL,
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED -> CONFIRMED -> COMPLETED，任一状态可 -> CANCELLED',
  `external_order_no` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '对方系统单号，Mock 阶段为空',
  `remark` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `doctor_id` bigint DEFAULT NULL COMMENT '排班医生 id；为空表示按科室挂号',
  `doctor_name` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '医生姓名快照',
  `checkin_at` datetime DEFAULT NULL COMMENT '本地签到时间；不代表院方侧已报到',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_booking_user` (`user_id`,`visit_time`),
  KEY `idx_booking_status` (`status`,`visit_time`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='预约单。状态迁移由 Service 校验，不依赖数据库约束';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `booking_order`
--

LOCK TABLES `booking_order` WRITE;
/*!40000 ALTER TABLE `booking_order` DISABLE KEYS */;
INSERT INTO `booking_order` VALUES (1,1,'Z2-JFL','内分泌科','2026-11-15 08:30:00','CONFIRMED','Z2-JFL-1001','空腹抽血，需禁食',NULL,NULL,NULL,'2026-12-03 05:45:37','2026-12-03 05:45:37',0),(2,1,'Z2-JFL','心血管内科','2026-11-22 14:00:00','CREATED',NULL,NULL,NULL,NULL,NULL,'2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `booking_order` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `chat_message`
--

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

--
-- Dumping data for table `chat_message`
--

LOCK TABLES `chat_message` WRITE;
/*!40000 ALTER TABLE `chat_message` DISABLE KEYS */;
/*!40000 ALTER TABLE `chat_message` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `doctor_brief_token`
--

DROP TABLE IF EXISTS `doctor_brief_token`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `doctor_brief_token` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `token_hash` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `expires_at` timestamp NOT NULL,
  `used_at` timestamp NULL DEFAULT NULL,
  `revoked` tinyint(1) NOT NULL DEFAULT '0',
  `viewer_ip` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_brief_token_hash` (`token_hash`),
  KEY `idx_brief_token_user` (`user_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医生端一次性看诊摘要分享令牌';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `doctor_brief_token`
--

LOCK TABLES `doctor_brief_token` WRITE;
/*!40000 ALTER TABLE `doctor_brief_token` DISABLE KEYS */;
/*!40000 ALTER TABLE `doctor_brief_token` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `his_push_batch`
--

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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院方推送的幂等记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `his_push_batch`
--

LOCK TABLES `his_push_batch` WRITE;
/*!40000 ALTER TABLE `his_push_batch` DISABLE KEYS */;
/*!40000 ALTER TABLE `his_push_batch` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `hospital`
--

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

--
-- Dumping data for table `hospital`
--

LOCK TABLES `hospital` WRITE;
/*!40000 ALTER TABLE `hospital` DISABLE KEYS */;
INSERT INTO `hospital` VALUES (1,'Z2-JFL','浙江大学医学院附属第二医院（解放路院区）（演示）','三甲','杭州','DEMO',1,'2026-12-03 05:45:37','2026-12-03 05:45:37',0),(2,'Z2-BJ','浙江大学医学院附属第二医院（滨江院区）（演示）','三甲','杭州','DEMO',1,'2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `hospital` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `hospital_credential`
--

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
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院方接入凭据';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `hospital_credential`
--

LOCK TABLES `hospital_credential` WRITE;
/*!40000 ALTER TABLE `hospital_credential` DISABLE KEYS */;
INSERT INTO `hospital_credential` VALUES (1,'Z2-JFL','z2jfl-demo-key','z2jfl-demo-secret-please-rotate-in-production','DEMO','信息科 0571-87783777',1,NULL,'2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `hospital_credential` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `hospital_place`
--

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

--
-- Dumping data for table `hospital_place`
--

LOCK TABLES `hospital_place` WRITE;
/*!40000 ALTER TABLE `hospital_place` DISABLE KEYS */;
INSERT INTO `hospital_place` VALUES (1,'Z2-JFL','REGISTER',NULL,'一站式综合服务中心（挂号 / 收费 / 医保审核 / 检查预约）','10号楼（名医馆）','1F','10号楼1楼设有综合服务中心，任一窗口可办理门诊相关医事服务（咨询、挂号收费、医保审核、医疗证明盖章、检查预约）。','门诊时间 7:00-17:00',15,10,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(2,'Z2-JFL','PHARMACY',NULL,'门诊药房','9号楼','1F','门诊药房位于9号楼1楼。先完成缴费，再凭取药单取药。','门诊时间 7:00-17:00',20,80,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(3,'Z2-JFL','LAB',NULL,'检验抽血 / 超声 / 心电图','10号楼（名医馆）','4F','10号楼4楼设检验抽血、超声诊断、心脏超声、心电图；常规检查不出楼即可完成。','门诊时间 7:00-17:00',30,20,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(4,'Z2-JFL','EXAM',NULL,'CT / 核磁共振','10号楼（名医馆）','2F','10号楼2楼设CT、核磁共振等检查。','门诊时间 7:00-17:00',40,40,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(5,'Z2-JFL','EXAM',NULL,'X线摄影','3号楼（B）','1F','X线摄影位于3号楼(B)1楼。','门诊时间 7:00-17:00',20,41,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(6,'Z2-JFL','EXAM',NULL,'内镜预约处','9号楼','3F','内镜预约位于9号楼3楼，需先预约再按约定时间前往。','门诊时间 7:00-17:00',30,42,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(7,'Z2-JFL','CLINIC','内分泌科','糖尿病中心','7号楼','2F','糖尿病中心位于7号楼2楼（解放路78号院区一侧）。','门诊时间 7:00-17:00',60,50,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(8,'Z2-JFL','CLINIC',NULL,'疼痛门诊','9号楼','4F','疼痛门诊位于9号楼4楼。','门诊时间 7:00-17:00',60,51,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(9,'Z2-JFL','CASHIER',NULL,'收费窗口（一站式综合服务中心内）','10号楼（名医馆）','1F','挂号、收费、医保审核在同一层，任一窗口可办理；自助机也可缴费。具体窗口以现场叫号为准。','门诊时间 7:00-17:00',10,70,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(10,'Z2-JFL','REPORT',NULL,'自助报告打印机 / 报告查询','10号楼（名医馆）','1F','血常规、生化类报告一般当天可打印；影像类报告见报告单上注明的领取时间。','门诊时间 7:00-17:00',10,60,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(11,'Z2-JFL','EXAM','心血管内科','平板运动试验','9号楼','5F','平板运动试验位于9号楼5楼。','门诊时间 7:00-17:00',40,43,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(12,'Z2-JFL','CLINIC',NULL,'名医门诊诊间','10号楼（名医馆）','5F-7F','名医门诊诊间位于10号楼5至7楼；保健名医的门诊大多安排在此。','门诊时间 7:00-17:00',60,52,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(13,'Z2-JFL','EXAM',NULL,'骨髓室','9号楼','11F','骨髓室位于9号楼11楼。','门诊时间 7:00-17:00',30,44,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(14,'Z2-JFL','PHARMACY',NULL,'急诊药房','8号楼','2F','急诊药房位于8号楼2楼，24小时服务急诊患者。','全天',15,81,'REAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(15,'Z2-JFL','REGISTER',NULL,'门诊挂号（9号楼）','9号楼','待确认','本院的门诊挂号与收费分散在多栋楼，9号楼设门诊挂号与收费窗口；具体楼层请以现场指示牌为准。','门诊时间 7:00-17:00',15,11,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(16,'Z2-BJ','REGISTER',NULL,'门诊大厅（挂号 / 收费 / 医保审核）','门诊楼','1F','滨江院区楼栋与楼层为示意数据，请以现场指示牌为准。挂号、收费、医保审核在门诊大厅同一层办理。','门诊时间 8:00-17:00',15,10,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(17,'Z2-BJ','LAB',NULL,'检验科采血窗口','门诊楼','2F','空腹抽血请先到采血窗口取号。具体位置以现场指示牌为准。','门诊时间 7:30-17:00',20,20,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(18,'Z2-BJ','CLINIC','骨科','骨科诊区','门诊楼','3F','骨科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,30,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(19,'Z2-BJ','CLINIC','心血管内科','心血管内科诊区','门诊楼','3F','心血管内科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,31,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(20,'Z2-BJ','CLINIC','消化内科','消化内科诊区','门诊楼','3F','消化内科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,32,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(21,'Z2-BJ','CLINIC','神经内科','神经内科诊区','门诊楼','4F','神经内科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,33,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(22,'Z2-BJ','CLINIC','内分泌科','内分泌科诊区','门诊楼','4F','内分泌科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,34,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(23,'Z2-BJ','CLINIC','全科医学科','全科医学科诊区','门诊楼','2F','全科医学科诊区位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',15,35,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(24,'Z2-BJ','EXAM',NULL,'影像中心（CT / 磁共振 / X 线）','医技楼','1F','影像检查位置为示意数据，请以现场指示牌为准。部分项目需要提前预约。','门诊时间 8:00-17:00',30,40,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(25,'Z2-BJ','EXAM',NULL,'超声与心电图室','医技楼','2F','超声、心电图位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',20,41,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(26,'Z2-BJ','REPORT',NULL,'自助报告打印机 / 报告查询台','门诊楼','1F','多数检查报告可在自助机打印，位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',10,60,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(27,'Z2-BJ','CASHIER',NULL,'收费窗口','门诊楼','1F','门诊大厅设收费窗口与自助机。位置为示意数据，请以现场指示牌为准。','门诊时间 8:00-17:00',10,70,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(28,'Z2-BJ','PHARMACY',NULL,'门诊药房','门诊楼','1F','门诊药房位置为示意数据。先完成缴费，再凭取药单取药。','门诊时间 8:00-17:00',20,80,'SAMPLE','2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `hospital_place` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `knowledge_doc`
--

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
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院方知识库文档';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `knowledge_doc`
--

LOCK TABLES `knowledge_doc` WRITE;
/*!40000 ALTER TABLE `knowledge_doc` DISABLE KEYS */;
INSERT INTO `knowledge_doc` VALUES (1,'解放路院区空腹抽血须知','NOTICE','Z2-JFL',NULL,'空腹抽血项目（如空腹血糖、肝功能、血脂检查）需在检查前 8 至 12 小时内禁食，可少量饮用白开水，避免饮用咖啡、浓茶、牛奶及含糖饮料。\n\n解放路院区常规检验抽血位于 10 号楼（名医馆）4 楼检验抽血窗口，建议于门诊时间 7:00 至 10:00 前往取号排队，慢病常规晨间口服药是否随水服用请遵医嘱。','ACTIVE','2026-01-01',NULL,2,'2026-11-14 00:00:00','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(2,'内分泌科就诊指南','DEPARTMENT_INTRO',NULL,'内分泌科','内分泌科主要诊治糖尿病、甲状腺疾病、高尿酸血症与痛风、骨质疏松及垂体肾上腺相关代谢疾病。\n\n初诊或跨院复诊患者建议携带近 3 个月的空腹及餐后血糖记录、糖化血红蛋白（HbA1c）化验单、肝肾功能报告以及正在使用的降糖药物清单，以便医生评估调药方案。','ACTIVE','2026-01-01',NULL,2,'2026-11-14 00:00:00','2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `knowledge_doc` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `medical_record`
--

DROP TABLE IF EXISTS `medical_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `medical_record` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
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
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='就诊记录。ocr_text 是脱敏后的，不是原文';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `medical_record`
--

LOCK TABLES `medical_record` WRITE;
/*!40000 ALTER TABLE `medical_record` DISABLE KEYS */;
INSERT INTO `medical_record` VALUES (1,1,'Z2-JFL','2026-09-12','内分泌科','2型糖尿病，血糖控制欠佳','空腹血糖 8.4 mmol/L，糖化血红蛋白 7.8%。建议调整饮食结构，三个月后复查糖化血红蛋白。','化验单-20260912.pdf',184320,'UPLOAD','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(2,1,'Z2-BJ','2026-10-20','内分泌科','2型糖尿病复诊','空腹血糖 7.9 mmol/L。患者自述近期在外院已查过血糖，本次未重复开具糖化血红蛋白。','门诊病历-20261020.pdf',102400,'UPLOAD','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(3,1,'Z2-JFL','2026-11-02','心血管内科','原发性高血压 2 级','血压 158/96 mmHg。建议低盐饮食，继续监测，两周后复查。','门诊病历-20261102.pdf',88064,'MANUAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(4,1,'Z2-JFL','2026-11-10','内分泌科','2型糖尿病，原发性高血压','血压 152/94 mmHg，空腹血糖 7.6 mmol/L。\n处方：\n二甲双胍缓释片 0.5g 每日2次 餐后\n氨氯地平片 5mg 每日1次 晨起\n阿司匹林肠溶片 100mg qd 餐后\n建议继续监测血压血糖，三个月后复查。','门诊病历-20261110.pdf',96256,'MANUAL','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(5,1,'Z2-JFL','2026-10-08','呼吸内科','体检胸片','检查名称：胸部正位片\nX线所见：两肺纹理清晰，未见明显实质性病变。心影大小形态在正常范围。双侧肺门不大。双侧膈面光滑，肋膈角锐利。\nX线诊断：心肺未见明显异常。','胸部正位片-20261008.pdf',524288,'UPLOAD','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(6,1,'Z2-JFL','2026-09-28','消化内科','腹部超声筛查','检查名称：腹部彩超\n超声所见：肝脏大小形态正常，实质回声均匀，肝内血管走行清晰。胆囊大小正常，壁光滑，腔内未见明显异常回声。胰腺显示清晰。脾脏不大。双肾大小形态正常，皮髓质分界清。\n超声提示：肝、胆、胰、脾、双肾未见明显异常。','腹部彩超-20260928.pdf',614400,'UPLOAD','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(7,1,'Z2-BJ','2026-10-15','呼吸内科','肺部结节复查','检查名称：胸部 CT 平扫\n检查所见：双侧胸廓对称。双肺见散在少许条索影，边界清。右肺上叶见一磨玻璃结节，直径约 4mm。纵隔居中，未见肿大淋巴结。心影不大。双侧胸腔未见积液。\n检查结论：1. 右肺上叶磨玻璃结节（约 4mm），建议 6-12 个月复查；2. 双肺少许陈旧性条索影。','胸部CT-20261015.pdf',2097152,'UPLOAD','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(8,1,'Z2-JFL','2026-10-22','消化内科','上腹不适待查','检查名称：胃镜\n内镜所见：食管黏膜光滑。贲门开闭好。胃底胃体黏膜光滑，未见溃疡。胃窦黏膜充血水肿，散在糜烂。幽门圆，开闭好。十二指肠球部及降段未见异常。\n内镜诊断：慢性非萎缩性胃炎伴糜烂。','胃镜-20261022.pdf',786432,'UPLOAD','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(9,1,'Z2-BJ','2026-11-05','心血管内科','高血压靶器官评估','检查名称：颈动脉彩超\n超声所见：双侧颈总动脉内中膜略增厚，右侧厚约 1.1mm。右侧颈动脉分叉处见强回声斑块，大小约 3.2×1.8mm，管腔未见明显狭窄。\n超声提示：双侧颈动脉内中膜增厚伴右侧斑块形成。','颈动脉彩超-20261105.pdf',552960,'UPLOAD','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(10,1,'Z2-JFL','2026-11-05','心血管内科','高血压常规检查','检查名称：十二导联心电图\n心电图特征：窦性心律，心率 72 次/分。PR 间期 160ms，QRS 时限 96ms，QT/QTc 400/420ms。ST 段无明显偏移。T 波直立。\n心电图诊断：窦性心律，大致正常心电图。','心电图-20261105.pdf',307200,'UPLOAD','2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `medical_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `patient_binding`
--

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
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者与院方绑定关系';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `patient_binding`
--

LOCK TABLES `patient_binding` WRITE;
/*!40000 ALTER TABLE `patient_binding` DISABLE KEYS */;
INSERT INTO `patient_binding` VALUES (1,1,'Z2-JFL','DEMO2026',1,'2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `patient_binding` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `patient_profile`
--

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
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者档案。过敏与慢病用 JSON，永远整份读写';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `patient_profile`
--

LOCK TABLES `patient_profile` WRITE;
/*!40000 ALTER TABLE `patient_profile` DISABLE KEYS */;
INSERT INTO `patient_profile` VALUES (1,1,1965,'MALE','[\"青霉素\"]','[\"高血压\",\"2型糖尿病\"]','[\"阿司匹林肠溶片\",\"二甲双胍\",\"氨氯地平\"]','2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `patient_profile` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `reminder_task`
--

DROP TABLE IF EXISTS `reminder_task`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `reminder_task` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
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
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='提醒任务。reason 字段是这张表的灵魂';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `reminder_task`
--

LOCK TABLES `reminder_task` WRITE;
/*!40000 ALTER TABLE `reminder_task` DISABLE KEYS */;
INSERT INTO `reminder_task` VALUES (1,1,'BOOKING',1,'明天早上空腹抽血，今晚 22 点后禁食','内分泌科复诊需要空腹血糖，请从今晚 22 点后停止进食，可少量饮水。','距就诊还有 24 小时，且该科室开具了空腹抽血项目',NULL,'2026-11-14 00:30:00','PENDING',NULL,'2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `reminder_task` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sys_notice`
--

DROP TABLE IF EXISTS `sys_notice`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_notice` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `title` varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL,
  `content` text COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '正文，课设阶段按纯文本渲染',
  `level` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'INFO' COMMENT 'INFO 通知 / WARN 提醒 / URGENT 紧急',
  `pinned` tinyint(1) NOT NULL DEFAULT '0' COMMENT '置顶；排序优先于发布时间',
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'DRAFT' COMMENT 'PUBLISHED / DRAFT',
  `published_at` datetime DEFAULT NULL COMMENT 'null 表示尚未发布',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_notice_published` (`status`,`published_at`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统公告。草稿只对管理端可见';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_notice`
--

LOCK TABLES `sys_notice` WRITE;
/*!40000 ALTER TABLE `sys_notice` DISABLE KEYS */;
INSERT INTO `sys_notice` VALUES (1,'门诊时间调整：11 月 25 日起周六门诊 8:00-12:00','为方便上班族就诊，自 11 月 25 日起，周六门诊时间调整为 8:00-12:00。请提前在预约页面选择对应时段，并按预约时间到院。','INFO',0,'PUBLISHED','2026-11-18 09:00:00','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(2,'流感高发期，发热患者请先到发热门诊分诊','近期流感就诊人数明显增加。如有发热、咳嗽等症状，请先到发热门诊分诊，不要直接前往普通门诊候诊区，以免交叉感染。','WARN',1,'PUBLISHED','2026-11-20 08:00:00','2026-12-03 05:45:37','2026-12-03 05:45:37',0),(3,'【草稿】12 月大型义诊活动安排','草稿：活动时间、地点与参与科室尚未最终确定，请勿对外发布。','INFO',0,'DRAFT',NULL,'2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `sys_notice` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sys_user`
--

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
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='认证主体。手机号即登录名；不收身份证、不做真实身份核验';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_user`
--

LOCK TABLES `sys_user` WRITE;
/*!40000 ALTER TABLE `sys_user` DISABLE KEYS */;
INSERT INTO `sys_user` VALUES (1,'demo',NULL,'$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG',NULL,'PATIENT',1,'2026-12-03 05:45:37','2026-12-03 05:45:37',0),(2,'admin','院方管理员','$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG',NULL,'ADMIN',1,'2026-12-03 05:45:37','2026-12-03 05:45:37',0),(3,'doctor','王医生','$2a$10$A8hrJ98MEdtngRppd5VVTOnxcg6SSOrhtjYUo9l3o3qQEY7.AYcwG',NULL,'DOCTOR',1,'2026-12-03 05:45:37','2026-12-03 05:45:37',0);
/*!40000 ALTER TABLE `sys_user` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `visit_step_progress`
--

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

--
-- Dumping data for table `visit_step_progress`
--

LOCK TABLES `visit_step_progress` WRITE;
/*!40000 ALTER TABLE `visit_step_progress` DISABLE KEYS */;
/*!40000 ALTER TABLE `visit_step_progress` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Dumping events for database 'zhidao'
--

--
-- Dumping routines for database 'zhidao'
--
-- ============================================================
-- 2026-12-15 大作业补齐模块（与 schema-mysql.sql / data-mysql.sql 同步）
-- ============================================================

DROP TABLE IF EXISTS `department`;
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='科室信息';
INSERT INTO `department` (`id`,`hospital_code`,`name`,`description`,`location`,`sort_order`,`enabled`) VALUES
  (1,'Z2-JFL','心血管内科','高血压、冠心病、心律失常等心血管疾病诊治','7号楼 2F',10,1),
  (2,'Z2-JFL','神经内科','头痛、头晕、脑血管病、癫痫等神经系统疾病诊治','7号楼 3F',20,1),
  (3,'Z2-JFL','内分泌科','糖尿病、甲状腺疾病、代谢性疾病诊治','7号楼 2F（糖尿病中心）',30,1),
  (4,'Z2-JFL','消化内科','胃肠、肝胆胰疾病诊治与内镜检查','9号楼 3F',40,1),
  (5,'Z2-JFL','骨科','骨折、关节、脊柱与运动损伤诊治','8号楼 2F',50,1),
  (6,'Z2-JFL','皮肤科','常见皮肤病、过敏性疾病诊治','8号楼 4F',60,1),
  (7,'Z2-JFL','全科医学科','常见病初诊、慢病管理与健康咨询','10号楼 3F',70,1),
  (8,'Z2-BJ','骨科','骨折、关节、脊柱与运动损伤诊治','1号楼 2F',10,1),
  (9,'Z2-BJ','心血管内科','高血压、冠心病、心律失常等心血管疾病诊治','2号楼 3F',20,1),
  (10,'Z2-BJ','消化内科','胃肠、肝胆胰疾病诊治与内镜检查','2号楼 4F',30,1),
  (11,'Z2-BJ','神经内科','头痛、头晕、脑血管病、癫痫等神经系统疾病诊治','3号楼 2F',40,1),
  (12,'Z2-BJ','内分泌科','糖尿病、甲状腺疾病、代谢性疾病诊治','3号楼 3F',50,1),
  (13,'Z2-BJ','全科医学科','常见病初诊、慢病管理与健康咨询','1号楼 3F',60,1);

DROP TABLE IF EXISTS `doctor`;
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医生资料';
INSERT INTO `doctor` (`id`,`user_id`,`hospital_code`,`department_id`,`name`,`title`,`specialty`,`intro`,`enabled`) VALUES
  (1,NULL,'Z2-JFL',1,'王医生（演示）','主任医师','高血压、冠心病、心力衰竭','从事心血管内科临床工作多年，擅长慢病长期管理。',1),
  (2,NULL,'Z2-JFL',2,'赵医生（演示）','副主任医师','头痛、头晕、脑血管病','擅长神经系统常见病与急症识别。',1),
  (3,NULL,'Z2-JFL',3,'陈医生（演示）','主任医师','糖尿病、甲状腺疾病','擅长糖尿病个体化治疗与并发症筛查。',1),
  (4,NULL,'Z2-JFL',4,'周医生（演示）','副主任医师','胃肠疾病、内镜诊疗','擅长慢性胃炎、消化道溃疡诊治。',1),
  (5,NULL,'Z2-JFL',5,'吴医生（演示）','主治医师','创伤、关节与脊柱疾病','擅长骨科常见病诊疗与康复指导。',1),
  (6,NULL,'Z2-JFL',6,'郑医生（演示）','主治医师','过敏性皮肤病、湿疹','擅长常见皮肤病规范治疗。',1),
  (7,NULL,'Z2-JFL',7,'孙医生（演示）','主治医师','全科常见病、慢病管理','提供初诊评估与转诊建议。',1),
  (8,NULL,'Z2-BJ',8,'钱医生（演示）','主任医师','关节疾病、运动损伤','擅长骨关节疾病阶梯治疗。',1),
  (9,NULL,'Z2-BJ',9,'冯医生（演示）','副主任医师','高血压、心律失常','擅长心血管慢病管理。',1),
  (10,NULL,'Z2-BJ',10,'褚医生（演示）','主治医师','胃肠疾病','擅长消化系统常见病诊治。',1),
  (11,NULL,'Z2-BJ',11,'卫医生（演示）','副主任医师','头晕、头痛、睡眠障碍','擅长神经内科常见病诊治。',1),
  (12,NULL,'Z2-BJ',12,'蒋医生（演示）','主治医师','糖尿病、甲状腺疾病','擅长内分泌代谢疾病诊疗。',1),
  (13,NULL,'Z2-BJ',13,'沈医生（演示）','主治医师','全科常见病','提供初诊与健康管理建议。',1);
UPDATE `doctor` SET `user_id` = (SELECT id FROM `sys_user` WHERE username='doctor') WHERE `id` = 1;

DROP TABLE IF EXISTS `doctor_schedule`;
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医生排班号源';
INSERT INTO `doctor_schedule` (`doctor_id`,`work_date`,`period`,`total_slots`,`remaining_slots`)
SELECT d.id, DATE_ADD(CURDATE(), INTERVAL x.n DAY), CASE WHEN y.p = 0 THEN 'AM' ELSE 'PM' END, 3, 3
FROM doctor d
CROSS JOIN (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7) x
CROSS JOIN (SELECT 0 AS p UNION ALL SELECT 1) y;

DROP TABLE IF EXISTS `visit_evaluation`;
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='患者就医评价';
INSERT INTO `visit_evaluation` (`booking_id`,`user_id`,`doctor_id`,`hospital_code`,`department`,`rating`,`content`)
SELECT 1, user_id, doctor_id, hospital_code, department, 5, '医生讲解清楚，候诊时间可接受。'
FROM booking_order WHERE id = 1;

DROP TABLE IF EXISTS `consultation_message`;
DROP TABLE IF EXISTS `consultation`;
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='在线咨询会话';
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='在线咨询消息';
INSERT INTO `consultation` (`id`,`user_id`,`doctor_id`,`title`,`symptom`,`status`) VALUES
  (1,1,3,'血糖控制咨询','近期空腹血糖偏高，想了解复查和饮食注意事项。','OPEN');
INSERT INTO `consultation_message` (`consultation_id`,`sender_id`,`sender_role`,`content`) VALUES
  (1,1,'PATIENT','医生您好，我最近空腹血糖 7.9，需要马上调整用药吗？');

DROP TABLE IF EXISTS `sys_role`;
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色与权限配置';
INSERT INTO `sys_role` (`id`,`code`,`name`,`description`,`permissions`,`enabled`) VALUES
  (1,'PATIENT','患者','患者端用户：预约、问诊、病历、评价、在线咨询','patient:profile,patient:booking,patient:chat,patient:record,patient:evaluation,patient:consult,service:read',1),
  (2,'DOCTOR','医生','医生工作台：患者信息、在线咨询、智能辅助诊断、预问诊摘要','doctor:patients,doctor:record,doctor:consult,doctor:ai,doctor:brief',1),
  (3,'ADMIN','管理员','管理后台：用户角色权限、院区科室医生、内容与统计、公共服务','*',1);

DROP TABLE IF EXISTS `medicine`;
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='药品库存与使用统计';
INSERT INTO `medicine` (`hospital_code`,`name`,`category`,`spec`,`stock`,`price`,`usage_count`) VALUES
  ('Z2-JFL','二甲双胍缓释片','降糖药','0.5g*30片',180,28.50,126),
  ('Z2-JFL','氨氯地平片','降压药','5mg*14片',240,19.80,98),
  ('Z2-JFL','阿司匹林肠溶片','抗血小板药','100mg*30片',320,15.20,143),
  ('Z2-JFL','奥美拉唑肠溶胶囊','消化系统用药','20mg*14粒',150,22.00,67),
  ('Z2-BJ','二甲双胍缓释片','降糖药','0.5g*30片',120,28.50,74),
  ('Z2-BJ','氨氯地平片','降压药','5mg*14片',140,19.80,61),
  ('Z2-BJ','布洛芬缓释胶囊','解热镇痛药','0.3g*20粒',200,17.50,58),
  ('Z2-BJ','阿莫西林胶囊','抗菌药','0.25g*24粒',90,14.80,45);

DROP TABLE IF EXISTS `weekly_report`;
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='医院周报';
INSERT INTO `weekly_report` (`hospital_code`,`title`,`week_start`,`week_end`,`content`,`submitter`,`status`) VALUES
  ('Z2-JFL','解放路院区第 50 周运营周报','2026-12-07','2026-12-13','本周门诊量稳步增长，心血管内科与内分泌科预约量居前；完成门诊导诊设备巡检。','院方管理员','PUBLISHED'),
  ('Z2-BJ','滨江院区第 50 周运营周报','2026-12-07','2026-12-13','本周骨科预约量上升，完成院内导航指示牌更新；下周计划开展慢病随访活动。','院方管理员','SUBMITTED');

DROP TABLE IF EXISTS `shared_resource`;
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院内资源共享';
INSERT INTO `shared_resource` (`hospital_code`,`title`,`resource_type`,`description`,`url`,`enabled`) VALUES
  ('Z2-JFL','门诊就医流程指南','GUIDE','从挂号、签到、就诊到取药的全流程说明。','/notices',1),
  ('Z2-JFL','空腹抽血注意事项','GUIDE','抽血前禁食时间与饮水要求。','/services',1),
  ('Z2-JFL','糖尿病饮食宣教手册','EDUCATION','常见主食升糖指数与三餐搭配建议。','/services',1),
  ('Z2-BJ','院内楼层导览图','GUIDE','门诊楼各楼层科室与检查地点分布。','/visit',1),
  ('Z2-BJ','慢病随访登记说明','GUIDE','高血压、糖尿病患者随访登记流程。','/services',1);

DROP TABLE IF EXISTS `chat_room_message`;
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='院内聊天室消息';
INSERT INTO `chat_room_message` (`hospital_code`,`sender_id`,`sender_name`,`sender_role`,`content`) VALUES
  ('Z2-JFL',1,'demo','PATIENT','请问解放路院区周六上午可以空腹抽血吗？'),
  ('Z2-JFL',2,'院方管理员','ADMIN','周六上午检验窗口正常开放，建议 7:00-10:00 前往。');

-- ---------------- 29. 导诊规则配置 ----------------
-- 说明：急症红线/分诊科室/安全审查的默认规则由应用首次启动时自动写入
-- （见 GuidanceRuleService.seedDefaultsIfEmpty），管理端 /admin/guidance-rules 可维护。
DROP TABLE IF EXISTS `guidance_rule`;
CREATE TABLE `guidance_rule` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `rule_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'RED_FLAG / DEPARTMENT / SAFETY',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '规则编码',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '规则名称',
  `pattern` text COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '换行分隔的 Java 正则表达式',
  `departments` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '科室规则：推荐科室，逗号分隔',
  `action` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '安全规则：rewritten/blocked/removed/flagged',
  `replacement` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '安全规则：改写文案',
  `content` varchar(2000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '红线指引 / 科室理由 / 安全规则说明',
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `sort_order` int NOT NULL DEFAULT '0',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_guidance_rule_type` (`rule_type`,`enabled`,`sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='导诊规则配置';

/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-03 13:46:00
