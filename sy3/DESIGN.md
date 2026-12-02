# `sy3` 设计与开发文档 — 智能预问诊与门诊预约挂号系统

> 本文档对应综合实验要求（《智能预问诊与门诊预约挂号》），基于主项目 [`jsj2434/`](../jsj2434/) 演进为独立子项目 `sy3/`，不修改 `jsj2434/` 与 [`hospital-registration/`](../hospital-registration/)。

---

## 1. 项目定位与技术栈

### 1.1 工程定位与隔离约束
- **子项目目录**：`sy3/`（独立 Maven 工程，与 `jsj2434/`、`hospital-registration/` 无代码依赖，可并行运行）。
- **Maven 坐标**：`groupId = com.zjsru`、`artifactId = sy3`、`version = 0.0.1-SNAPSHOT`。
- **Java 根包名**：`com.zjsru.sy3`。
- **默认端口**：**`8084`**（避开 `jsj2434` 的 8083 与 `hospital-registration` 的 8082）。
- **构建与环境规范**（对齐仓库 [AGENTS.md](../AGENTS.md)）：
  - JDK：**21**（本机 `D:\pc\.jdks\graalvm-jdk-21.0.7`，运行前显式设置 `$env:JAVA_HOME`）。
  - Maven：沿用项目自带 `.\mvnw.cmd`（保留 `.mvn/settings.xml` 与 `.mvn/maven.config` 镜像配置）。

### 1.2 技术栈选型

| 层级 | 选型与版本 | 说明 |
| --- | --- | --- |
| 基础框架 | Spring Boot **3.5.9** | 与 Spring AI 1.1.x 配套 |
| 语言 | Java **21** | 使用 `record`、Switch 表达式等现代特性 |
| 持久层 | MyBatis **3.0.5** + MySQL **8** | XML Mapper 统一放在 `src/main/resources/mapper/` |
| 安全认证 | Spring Security **6** | 数据库 RBAC + BCrypt 密码校验 + **开启 CSRF** + `SavedRequest` 回跳 |
| 前端渲染 | Thymeleaf + **Vue 3**（CDN） | Thymeleaf 渲染页面骨架与服务端变量，Vue 3 负责交互，不引入 Vite/Webpack 等前端构建工具；静态风格复用 `jsj2434` 的离线 Material Design 资产 |
| AI 接入 | `spring-ai-starter-model-openai` **1.1.2** | 沿用 `jsj2434` 的 OpenAI 兼容网关（`https://www.anzhiyu.com`，默认模型 `deepseek-v4.1-flash-1017`） |

### 1.3 AI 模型架构与切换说明（答辩要点）
1. **`ChatModel` / `ChatClient` / `Prompt` 三者关系**：
   - `ChatModel` 是底层模型抽象接口（仅定义 `call(Prompt)`），负责与具体大模型网关（OpenAI 兼容协议或 DashScope）通信；
   - `Prompt` 封装发往模型的一次请求载荷，内部包含有序的 `Message` 列表（`SystemMessage`、`UserMessage`、`AssistantMessage`）及模型选项；
   - `ChatClient` 是面向业务的高层流式 Builder（`ChatClient.create(chatModel)`），通过 `.system(...)`、`.messages(...)`、`.call().content()` 组装 `Prompt` 并委托 `ChatModel` 执行。
2. **为什么必须由调用方回传历史（模型无状态）**：
   - 大模型 HTTP API 本身无会话记忆，每次请求相互独立。要实现连贯多轮对话，必须由前端保存已成功轮次的原始文本（`text`），每轮把 `user`/`assistant` 交替序列随本次提问一起提交给后端，后端拼接后交由 `Prompt` 发送（上限 12 条）。
3. **零业务代码切换 DashScope / 本地模型**：
   - 业务层 `AiConsultService` 只依赖 Spring AI 标准接口 `ChatModel`（由构造函数注入并创建 `ChatClient`），不耦合任何供应商 SDK 类。
   - 若部署环境切换到阿里云通义千问（`spring-ai-alibaba-starter-dashscope:1.1.2.1` + `qwen-plus` + `DASH_SCOPE_API_KEY`）或本地 Ollama 开源模型，只需替换 `pom.xml` 中的 starter 依赖和 `application.properties` 配置，**`AiConsultService` 与控制器代码一行无需修改**。

---

## 2. 数据库设计（方案 A：复用 + 增量）

共用本地 MySQL 8 数据库 **`mybatis`**，初始化脚本放在 **`sy3/db/sy3-init.sql`**。脚本严格遵循「**幂等、只新增/补列、不 `DROP`、不破坏 `jsj2434` 与 `hospital-registration` 既有数据**」原则，利用 `add_column_if_absent` 存储过程兼容 MySQL 8 无 `ADD COLUMN IF NOT EXISTS` 的限制。

### 2.1 复用表与增量改造

| 原表 | 复用方式 | 增量变更内容 |
| --- | --- | --- |
| `sys_user` | 复用认证账号 | 保留 `admin` / `doctor` / `patient`（密码 `1234` BCrypt）；`INSERT IGNORE` 增量补入 **`doctor2`**（密码 `1234`，用于双医生工作台数据隔离验收）与 **`patient2`**（密码 `1234`，用于并发抢最后一个号验收） |
| `sys_role` | 复用角色表 | 保留 `1: ADMIN`、`2: DOCTOR`、`3: PATIENT` |
| `sys_user_role` | 复用角色绑定 | 保留 `1→1, 2→2, 3→3`；补入 `doctor2 → DOCTOR`、`patient2 → PATIENT` |
| `doctor_department` | 复用科室表 | 幂等增加 **`dept_desc VARCHAR(255)`**（一句话简介）；为 `dept_name` 添加索引 `idx_dept_name` 便于检索；`UPDATE` 回填 6 个既有科室（心内科、儿科、内科、外科、神经科、皮肤科）的简介 |
| `doctor_info` | 复用医生表 | 幂等确保存在 **`specialty VARCHAR(255)`**（专业专长，与 `hospital-registration` 列名兼容，仅在缺失时追加并回填）与 **`user_id BIGINT NULL`**（关联 `sys_user.id`，建唯一索引 `uk_doctor_user_id`）；绑定 `doctor` → `doctor_info.id = 1`（张伟，心内科）、`doctor2` → `doctor_info.id = 2`（李娜，儿科） |

### 2.2 新建表 DDL 设计

#### (1) 排班与号源表 `sy3_schedule`

```sql
CREATE TABLE IF NOT EXISTS `sy3_schedule` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '排班主键',
  `doctor_id`  INT          NOT NULL COMMENT '医生ID，关联 doctor_info.id',
  `visit_date` DATE         NOT NULL COMMENT '出诊日期',
  `slot`       VARCHAR(16)  NOT NULL COMMENT '就诊时段：AM(上午) / PM(下午)',
  `total`      INT          NOT NULL DEFAULT 10 COMMENT '总号源数',
  `remaining`  INT          NOT NULL DEFAULT 10 COMMENT '剩余号源数',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_doctor_date_slot` (`doctor_id`, `visit_date`, `slot`),
  INDEX `idx_visit_date` (`visit_date`),
  CONSTRAINT `fk_sy3_schedule_doctor` FOREIGN KEY (`doctor_id`) REFERENCES `doctor_info` (`id`)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_sy3_remaining_non_neg` CHECK (`remaining` >= 0 AND `remaining` <= `total`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='sy3 医生排班与号源表';
```

- **种子数据**：初始化脚本生成未来 7 天（`CURDATE() + 1` 至 `CURDATE() + 7`）主要医生的 `AM` / `PM` 排班，并在特定日期设置 `total = 1, remaining = 1` 的紧俏号源，便于演示与并发超卖测试；同时可预置少量当天排班供 `doctor/workbench` 默认当日视图检验。

#### (2) 预约记录表 `sy3_appointment`

```sql
CREATE TABLE IF NOT EXISTS `sy3_appointment` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '预约主键',
  `appointment_no`  VARCHAR(32)  NOT NULL COMMENT '预约号，如 A202612020001',
  `patient_user_id` BIGINT       NOT NULL COMMENT '患者用户ID，关联 sys_user.id',
  `doctor_id`       INT          NOT NULL COMMENT '医生ID，关联 doctor_info.id',
  `schedule_id`     BIGINT       NOT NULL COMMENT '排班ID，关联 sy3_schedule.id',
  `visit_date`      DATE         NOT NULL COMMENT '就诊日期',
  `slot`            VARCHAR(16)  NOT NULL COMMENT '就诊时段：AM / PM',
  `status`          VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING(待就诊)/COMPLETED(已就诊)/CANCELLED(已取消)',
  `active_flag`     TINYINT      GENERATED ALWAYS AS (IF(`status` = 'PENDING', 1, NULL)) STORED COMMENT '有效占位标记：仅 PENDING 为 1，取消/完成后为 NULL',
  `created_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
  `updated_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_appointment_no` (`appointment_no`),
  UNIQUE KEY `uk_active_patient_slot` (`patient_user_id`, `doctor_id`, `visit_date`, `slot`, `active_flag`),
  INDEX `idx_patient_created` (`patient_user_id`, `created_at`),
  INDEX `idx_doctor_date_status` (`doctor_id`, `visit_date`, `status`),
  CONSTRAINT `fk_sy3_appt_patient`  FOREIGN KEY (`patient_user_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_sy3_appt_doctor`   FOREIGN KEY (`doctor_id`)       REFERENCES `doctor_info` (`id`),
  CONSTRAINT `fk_sy3_appt_schedule` FOREIGN KEY (`schedule_id`)     REFERENCES `sy3_schedule` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='sy3 患者预约挂号记录表';
```

- **核心并发索引设计说明**：
  - 实验要求「同一患者、同一医生、同一日期时段只能存在一条有效预约」，同时「取消后号源回补、允许重新预约」。
  - 若直接对 `(patient_user_id, doctor_id, visit_date, slot)` 建唯一索引，患者取消后将无法再次预约同一时段；而通过 MySQL 8 存储生成列 `active_flag`（`PENDING` 时为 `1`，`CANCELLED`/`COMPLETED` 时为 `NULL`）建立联合唯一索引 `uk_active_patient_slot`，利用 **MySQL 唯一索引对 `NULL` 值不互斥** 的特性，既可在高并发下 100% 防止同一患者重复抢号，又支持取消后重约。

---

## 3. 角色与权限矩阵、路由清单及认证策略

### 3.1 角色与权限矩阵（对齐文档表 3）

| 功能 | 游客（未登录） | 患者 `PATIENT` | 医生 `DOCTOR` | 管理员 `ADMIN` | 服务端拦截方式 |
| --- | --- | --- | --- | --- | --- |
| 浏览科室首页、检索科室 | 允许 | 允许 | 允许 | 允许 | `permitAll()` |
| 查看科室下医生列表 | 拦截（302 跳 `/login`） | 允许 | 允许 | 允许 | `hasAnyRole("PATIENT","DOCTOR","ADMIN")` |
| 查看医生详情 | 拦截（302 跳 `/login`） | 允许 | 允许 | 允许 | `hasAnyRole("PATIENT","DOCTOR","ADMIN")` |
| 提交 / 取消预约 | 拦截 | **允许** | 拦截（403） | 拦截（403） | `hasRole("PATIENT")` |
| 查看「我的预约」 | 拦截 | **允许** | 拦截（403） | 拦截（403） | `hasRole("PATIENT")` |
| 查看本科室/本人当日预约 | 拦截 | 拦截（403） | **允许** | 允许 | `hasAnyRole("DOCTOR","ADMIN")` |
| 智能预问诊对话 | 由 `app.ai.demo-mode` 控制 | 允许 | 允许 | 允许 | 默认 `authenticated()`；`demo-mode=true` 时放行 |

> 强调：前端按角色隐藏按钮仅改善交互，**所有“不可”动作均在 `SecurityFilterChain` + Service 归属校验中强制执行**，地址栏直输 URL 或脚本直接调接口均会被拦截。

### 3.2 路由清单（同一功能唯一入口，页面/接口/权限一一对应）

| 类型 | 方法 | 路径 | 权限要求 | 职责说明 |
| --- | --- | --- | --- | --- |
| 页面 | GET | `/`、`/index` | 公开 | 科室首页：展示全部科室 + 模糊检索框 + 入口导航 |
| 页面 | GET | `/login` | 公开 | 登录页（用户名、密码、`_csrf` 隐藏域、错误/退出提示） |
| 安全 | POST | `/login` | 公开 | Spring Security 表单登录处理 |
| 安全 | POST | `/logout` | 已登录 | Spring Security 注销（开启 CSRF 后必须用 POST 表单提交） |
| 页面 | GET | `/ai-consult` | 需登录（演示开关 `true` 时公开） | 智能预问诊页（Thymeleaf + Vue 3） |
| API | POST | `/api/public/ai/consult` | 需登录（演示开关 `true` 时公开） | 多轮问诊接口 `{symptom, history}` → `Result<String>` |
| 页面 | GET | `/department/{id}` | 已登录（全角色） | 科室详情与医生列表页（支持 `?sort=title` / `?sort=remaining`） |
| 页面 | GET | `/doctor/{id}` | 已登录（全角色） | 医生详情页（姓名、职称、专长、未来排班与剩余号源、预约入口） |
| 页面 | GET | `/appointment/create` | 仅 `PATIENT` | 预约确认页（接收 `?doctorId=&scheduleId=` 或 `?doctorId=&visitDate=&slot=`） |
| API | POST | `/api/appointment/create` | 仅 `PATIENT` | 提交预约 `{doctorId, visitDate, slot}` → `Result<AppointmentCreateVO>` |
| 页面 | GET | `/appointment/my` | 仅 `PATIENT` | 我的预约页面（按提交时间倒序、取消操作） |
| API | POST | `/api/appointment/cancel` | 仅 `PATIENT` | 取消预约 `{appointmentId}` → `Result<Void>` |
| 页面 | GET | `/doctor/workbench` | `DOCTOR` / `ADMIN` | 医生工作台（默认当日、日期切换、状态筛选、患者姓名模糊查） |
| API | GET | `/api/doctor/appointments` | `DOCTOR` / `ADMIN` | 医生工作台 JSON 查询接口（供前端筛选或联调） |
| 错误 | GET | `/error/403`（及 404/500） | 公开/兜底 | 友好错误页面 |

> 清理 `jsj2434` 历史冗余演示路由（如 `/toLogin`、`/toMain`、`/doctorList`、`/doctorQuery`、`/selectAllUsers`、`/test/**`、`/api/public/ai/consult` GET 等），确保“同一功能只有一个入口”，避免安全过滤规则被旁路前缀绕过。

### 3.3 认证回跳与 CSRF 配置

1. **登录后回跳原始受限地址**：
   - 使用 Spring Security 默认 `HttpSessionRequestCache` 保存未登录访问受限地址（如 `/department/1`）产生的 `SavedRequest`。
   - 自定义 `AuthenticationSuccessHandler`：
     - 先读取 `requestCache.getRequest(request, response)`；若存在 `SavedRequest`，**直接重定向回 `savedRequest.getRedirectUrl()`**（解决“点击科室跳登录，登录后自动回原科室而非回首页”的核心要求）。
     - 若无 `SavedRequest`（用户直接访问 `/login` 登录），再按角色跳默认首页：`DOCTOR → /doctor/workbench`、`PATIENT → /`、`ADMIN → /`。
2. **开启 CSRF 防护**：
   - 移除 `csrf.disable()`，恢复 Spring Security 6 默认 CSRF 保护。
   - 所有 Thymeleaf POST 表单（`/login`、`/logout`、预约/取消表单如有）使用 `th:action="@{...}"` 自动注入 `_csrf` 隐藏字段。
   - 所有页面 `<head>` 统一注入 `<meta name="_csrf" th:content="${_csrf.token}">` 与 `<meta name="_csrf_header" th:content="${_csrf.headerName}">`，前端 `fetch` 请求统一读取并放入请求头。
3. **统一无权限（403）响应**：
   - 自定义 `AccessDeniedHandler`：若请求路径以 `/api/` 开头或 `Accept` 含 `application/json`，返回 HTTP **403** + JSON `{"code":500,"msg":"无权执行该操作","data":null}`（或保持 403 状态码下前端可解析的 `Result`）；普通页面请求则保持 HTTP 403 状态并转发至 `/error/403` 友好页。
   - 自定义 `AuthenticationEntryPoint`（或区分 API 未登录）：`/api/**` 未登录直接返回 HTTP **401** + `Result` JSON，页面请求则 302 重定向到 `/login`（保留 `SavedRequest`），避免前端 `fetch` 拿回登录页 HTML。

---

## 4. 统一返回契约与异常处理

### 4.1 统一响应结构 `Result<T>`
全项目所有 `/api/**` 接口统一使用 `com.zjsru.sy3.domain.Result<T>`：
- 字段固定：`int code`、`String msg`、`T data`。
- 约定值：成功 `code = 200`，失败 `code = 500`（不再混用其他格式）。
- 构造方法：
  - `Result.success(T data)` → `{code: 200, msg: "操作成功", data}`
  - `Result.success(String msg, T data)` → 如 `Result.success("预约成功", data)`
  - `Result.fail(String msg)` → `{code: 500, msg, data: null}`

示例（对齐文档代码块 1）：
```json
// POST /api/appointment/create 成功
{ "code": 200, "msg": "预约成功", "data": { "appointmentNo": "A202612020001" } }

// POST /api/appointment/create 失败
{ "code": 500, "msg": "该时段号源已约满，请选择其他时段", "data": null }
```

### 4.2 全局异常处理设计
1. **API 全局异常处理器 `GlobalApiExceptionHandler`（`@RestControllerAdvice(basePackages = "com.zjsru.sy3.controller")` 或按请求/注解限定，配合 `@Order(1)`）**：
   - `BusinessException` → 记录 WARN 日志（含当前用户名与业务错误），返回 `Result.fail(e.getMessage())`。
   - `DuplicateKeyException` → 记录 WARN 日志，返回 `Result.fail("您已预约该医生该时段，请勿重复提交")`（绝不将 `SQLException` 原文返回前端）。
   - `MethodArgumentNotValidException` / `BindException` / `HttpMessageNotReadableException` → 记录 WARN 日志，提取首条可读字段提示，返回 `Result.fail(...)`。
   - `DataAccessException` / `Exception` → 记录 ERROR 完整堆栈（含当前用户与请求 URI），返回 `Result.fail("系统繁忙，请稍后重试")`（绝不泄漏 SQL 或堆栈原文）。
2. **页面异常与 404 兜底**：
   - 自定义 `ResourceNotFoundException`（如 `/department/999`、`/doctor/999` 不存在）：由 `@ControllerAdvice` 页面异常处理器返回 HTTP 404 状态及友好的 `error/404.html`（显示“未找到对应科室或医生信息” + 返回首页链接），绝不抛 500 白屏。
   - `templates/error/403.html`、`404.html`、`500.html` 由 Spring Boot `ErrorViewResolver` / 错误模板自动接管未知页面错误。

---

## 5. 五大业务模块详细设计

### 5.1 任务一：智能预问诊（多轮问答）
- **组件复用与改造**：复用 `jsj2434` 的 `ChatTurn(String role, String content)`、`AiConsultService`、`AiConsultController`、`ai-consult.html`。
- **关键改动点**：
  1. **提示词调整（严格对齐文档第五节验收判据）**：
     - 首轮直接针对症状给出 1–3 个推荐科室与就医前注意事项，并在首轮回答末尾附「本建议仅供参考，不能替代医生诊断。」
     - 第二轮起：先简短承接患者新补充的信息（如“结合您前面提到的三天发热…”），再直接回答当前问题；**不重复已经说过的内容、不每轮重发完整分诊报告、后续轮次不再重复输出免责声明**。
     - 保持急症识别（胸痛、呼吸困难、意识不清、大出血等立即提示急诊）。
  2. **多轮上下文控制**：
     - 历史上限 `MAX_HISTORY_MESSAGES = 12`（前后端一致），超出按时间最早截断，保留最近 12 条。
     - `.system(SYSTEM_PROMPT)` 与 `.messages(history + currentUser)` 严格分开传，保证确认序列条数依次为 **2 条、4 条、6 条**（`SYSTEM` + 历史 + 本次 `USER`）。
  3. **演示模式开关**：
     - 在 `application.properties` 定义 `app.ai.demo-mode=${AI_DEMO_MODE:false}`（**默认与提交态必须为 `false`**）。
     - `WebAuthConfig` 注入该布尔配置：仅当 `true` 时对 `/ai-consult` 与 `/api/public/ai/consult` 放行，其余路由仍按表 3 拦截；为 `false` 时，访问问诊页需登录。
  4. **前端交互细节**：
     - 对话气泡区分「我」与「AI 预问诊助手」，提供「新对话」按钮清空 `messages` 与上下文。
     - 每条消息双存 `text`（原文，供回传）与 `html`（转义 + 展示格式化），仅 `ok: true` 的轮次进入 `history`，所有用户输入与 AI 返回在渲染前均经过 `escapeHtml` 转义防 XSS。
  5. **日志要求**：在 `AiConsultController` / `AiConsultService` 记录当前用户名、请求消息总条数（如 `totalMessages=2/4/6`）及调用异常原因（不记录敏感 Key）。

### 5.2 任务二：科室浏览与检索
- **首页（`/`、`/index`）**：
  - 公开访问，展示全量科室卡片列表，每张卡片至少包含：**科室名称（`deptName`）、一句话简介（`deptDesc`）、门诊位置（`location`）**。
  - 提供检索框 `GET /?keyword=...`，后端通过 MyBatis `<where>` + `LIKE CONCAT('%', #{keyword}, '%')` 匹配 `dept_name` 或 `location`（参数化查询，严禁字符串拼接）。
  - 检索无结果时显示明确空状态提示（如“未找到与「xxx」匹配的科室，请更换关键词重试”），并回显关键词（Thymeleaf `th:value` 自动 HTML 转义防 XSS）。
  - 点击科室卡片跳转 `/department/{id}`，由过滤器拦截未登录访问并记录 `SavedRequest`，登录后自动跳回该科室页。

### 5.3 任务三：医生列表与医生详情
- **科室详情页（`GET /department/{id}`）**：
  - 校验科室存在性，不存在则抛 `ResourceNotFoundException` 返回友好 404 页。
  - 展示科室基本信息（名称、简介、位置、电话）以及该科室下全部医生列表：姓名、职称、专长摘要、最近排班剩余总号源。
  - 支持排序参数 `?sort=title`（按 `FIELD(title, '主任医师', '副主任医师', '主治医师', '住院医师')` 排）与 `?sort=remaining`（选做：按未来剩余号源降序）。
- **医生详情页（`GET /doctor/{id}`）**：
  - 校验医生存在性，不存在返回友好 404 页（不抛 500）。
  - 展示医生姓名、性别、职称、所属科室、专业专长，以及**未来可预约的出诊日期（`visit_date > CURDATE()`）、时段（上午 `AM` / 下午 `PM`）与剩余号源数**。
  - 对剩余号源为 `0` 的时段置灰不可点；仅登录角色为 `PATIENT` 时可点击进入 `/appointment/create`（`DOCTOR`/`ADMIN` 访问详情页仅展示信息，且若直接请求预约路由会被 Security 返回 403）。

### 5.4 任务四：预约挂号与取消
- **创建预约（`GET /appointment/create` 页面 + `POST /api/appointment/create` 接口）**：
  - 权限：仅 `PATIENT`。患者身份从 `SecurityContextHolder` 当前登录用户名反查 `sys_user.id`，**不信任前端传入的 `patientUserId`**。
  - 请求体：`{ "doctorId": 1, "visitDate": "2026-12-03", "slot": "AM" }`（使用 Jakarta Validation `@NotNull` / `@NotBlank` 校验）。
  - **业务与状态校验（在 `AppointmentServiceImpl.createAppointment` 内完成）**：
    1. 日期校验：只允许预约未来日期（`visitDate.isAfter(LocalDate.now())`，今天及过去日期直接拒绝并返回提示“仅支持预约明日及之后的号源”）。
    2. 时段校验：`slot` 仅允许 `AM` 或 `PM`。
    3. 排班校验：按 `(doctorId, visitDate, slot)` 查询 `sy3_schedule`；不存在则提示“该医生在该日期时段暂无出诊排班”；`remaining <= 0` 则提示“该时段号源已约满，请选择其他时段”。
    4. 幂等/重复预约校验：前置查询是否存在 `PENDING` 状态同 `(patientUserId, doctorId, visitDate, slot)` 记录，存在则提示“您已预约该医生该时段，请勿重复提交”。
  - **事务与并发防超卖方案（`@Transactional(rollbackFor = Exception.class)`）**：
    - 采用 **乐观锁条件更新 + 数据库唯一索引兜底**（比悲观行锁 `FOR UPDATE` 并发吞吐更高、无死锁风险，且比纯应用层检查更可靠）：
      1. 执行原子扣减：`UPDATE sy3_schedule SET remaining = remaining - 1 WHERE id = #{scheduleId} AND remaining > 0`。
      2. 若影响行数 `== 0`，说明并发下最后一个号已被抢光，抛 `BusinessException("该时段号源已约满，请选择其他时段")`（事务无脏写）。
      3. 生成唯一预约号（如 `A` + `yyyyMMdd` + 当日序列/随机 4 位，或基于数据库自增/时间戳+序列保证唯一）并 `INSERT INTO sy3_appointment`。
      4. 若并发情况下同一患者同时发出两个请求导致步骤 3 触发 `DuplicateKeyException`（命中 `uk_active_patient_slot`），Spring 事务自动回滚步骤 1 的扣减（号源不丢失），并由异常转换抛出 `BusinessException("您已预约该医生该时段，请勿重复提交")`。
    - *并发方案对比（供实验报告引用）*：方案① 乐观锁条件更新（`remaining > 0`）解决超卖，配合唯一索引 `uk_active_patient_slot` 解决同患者并发重复下单，无需长持有行锁，失败表现为返回清晰业务提示 `code=500` 且号源数精确守恒。
- **我的预约与取消（`GET /appointment/my` + `POST /api/appointment/cancel`）**：
  - 列表查询：按 `created_at DESC` 倒序展示医生姓名、科室名称、就诊日期、时段、状态、预约号；仅 `PENDING` 状态渲染「取消预约」按钮。
  - **取消预约事务与状态机校验（`@Transactional(rollbackFor = Exception.class)`）**：
    1. 归属与状态前置查询：根据 `appointmentId` 查询记录；若不存在或 `patient_user_id != currentUserId`，拒绝操作（防越权取消他人预约）。
    2. 状态机守卫：若状态不是 `PENDING`（如 `COMPLETED` 或 `CANCELLED`），直接拒绝并返回“当前预约状态不可取消”（防止通过接口篡改已就诊/已取消记录）。
    3. 原子状态流转：`UPDATE sy3_appointment SET status = 'CANCELLED' WHERE id = #{id} AND patient_user_id = #{userId} AND status = 'PENDING'`。
    4. 仅当影响行数 `== 1` 时，同事务回补号源：`UPDATE sy3_schedule SET remaining = remaining + 1 WHERE id = #{scheduleId}`；若影响行数 `== 0`（并发重复取消），抛 `BusinessException("该预约已处理，请勿重复取消")`。

### 5.5 任务五：医生端预约查询
- **入口**：`GET /doctor/workbench`（页面）与 `GET /api/doctor/appointments`（JSON）。
- **核心数据隔离（防越权）**：
  - **绝不接收请求参数 `doctorId`**。服务层从 `Authentication.getName()` 取当前登录账号，查询 `sys_user` → 关联 `doctor_info.user_id` 反查当前登录医生的 `doctor_id`；若管理员登录或账号未绑定医生档案，给出明确提示“当前账号未绑定医生排班档案”。
- **查询条件与健壮性**：
  - 参数：`date`（String，可选，默认当天 `LocalDate.now()`）、`status`（可选：`ALL` / `PENDING` / `COMPLETED` / `CANCELLED`）、`patientName`（选做：患者用户名/姓名模糊匹配）。
  - **非法输入防护**：若传入空日期字符串则回退当天；若日期格式非法（如 `2026-99-99` 或 `abc`），**捕获 `DateTimeParseException` 不报 500**，返回空列表并在页面提示“日期格式无效，请使用 YYYY-MM-DD 格式”。
  - 返回列表字段：预约号（`appointmentNo`）、患者姓名/账号（`patientName`）、就诊日期（`visitDate`）、时段（`slot`）、状态（`status`）、提交时间（`createdAt`）。

---

## 6. 代码目录规划

```text
sy3/
├── .mvn/                                  # 从 jsj2434 复制 wrapper 与阿里云镜像配置
├── mvnw / mvnw.cmd
├── pom.xml                                # artifactId=sy3, Boot 3.5.9, Spring AI OpenAI 1.1.2
├── README.md                              # 运行说明、账号、路由与验证记录
├── DESIGN.md                              # 本设计与开发文档
├── db/
│   └── sy3-init.sql                       # 方案 A 幂等增量 SQL（扩列 + 新建 sy3_schedule / sy3_appointment + 种子数据）
└── src/
    ├── main/
    │   ├── java/com/zjsru/sy3/
    │   │   ├── Sy3Application.java
    │   │   ├── config/
    │   │   │   ├── WebAuthConfig.java             # SecurityFilterChain, CSRF, SavedRequest 回跳, 401/403 处理
    │   │   │   └── AiDemoProperties.java          # app.ai.demo-mode 配置属性绑定
    │   │   ├── controller/
    │   │   │   ├── HomeController.java            # GET / /index (科室首页+检索), GET /login
    │   │   │   ├── NavigationAdvice.java          # 注入 navUsername / navRole / demoMode
    │   │   │   ├── DepartmentController.java      # GET /department/{id}
    │   │   │   ├── DoctorController.java          # GET /doctor/{id}
    │   │   │   ├── AppointmentController.java     # /appointment/create, /appointment/my, /api/appointment/*
    │   │   │   ├── DoctorWorkbenchController.java # /doctor/workbench, /api/doctor/appointments
    │   │   │   └── AiConsultController.java       # /ai-consult, POST /api/public/ai/consult
    │   │   ├── domain/
    │   │   │   ├── Result.java                    # {code, msg, data}
    │   │   │   ├── SysUser.java
    │   │   │   ├── Department.java
    │   │   │   ├── Doctor.java
    │   │   │   ├── Schedule.java
    │   │   │   ├── Appointment.java
    │   │   │   ├── AppointmentVO.java             # 预约列表/结果展示视图对象
    │   │   │   └── AppointmentCreateRequest.java  # 预约提交请求 DTO（含 Bean Validation）
    │   │   ├── exception/
    │   │   │   ├── BusinessException.java
    │   │   │   ├── ResourceNotFoundException.java
    │   │   │   ├── GlobalApiExceptionHandler.java # /api/** 统一兜底返回 Result
    │   │   │   └── GlobalPageExceptionHandler.java# 页面 404/500 友好兜底
    │   │   ├── mapper/
    │   │   │   ├── UserMapper.java
    │   │   │   ├── DepartmentMapper.java
    │   │   │   ├── DoctorMapper.java
    │   │   │   ├── ScheduleMapper.java
    │   │   │   └── AppointmentMapper.java
    │   │   └── service/
    │   │       ├── DataBaseUserDetailsService.java
    │   │       ├── DepartmentService.java / DepartmentServiceImpl.java
    │   │       ├── DoctorService.java / DoctorServiceImpl.java
    │   │       ├── AppointmentService.java / AppointmentServiceImpl.java
    │   │       ├── AiConsultService.java
    │   │       └── ChatTurn.java
    │   └── resources/
    │       ├── application.properties             # port=8084, env 占位, app.ai.demo-mode=false
    │       ├── mapper/
    │       │   ├── UserMapper.xml
    │       │   ├── DepartmentMapper.xml
    │       │   ├── DoctorMapper.xml
    │       │   ├── ScheduleMapper.xml
    │       │   └── AppointmentMapper.xml
    │       ├── static/                            # 离线 Material Design 资产（复用 jsj2434）
    │       └── templates/
    │           ├── fragments/appbar.html
    │           ├── index.html                     # 科室首页 + 检索框 + 空结果提示
    │           ├── login.html                     # 含 _csrf 隐藏域
    │           ├── ai-consult.html                # 智能预问诊（Vue 3 + CSRF + 双存 text/html）
    │           ├── departmentDetail.html          # 科室详情 + 医生列表（排序）
    │           ├── doctorDetail.html              # 医生详情 + 未来排班时段选择
    │           ├── appointmentCreate.html         # 预约提交确认页
    │           ├── myAppointments.html            # 我的预约 + 状态展示 + 取消
    │           ├── doctorWorkbench.html           # 医生工作台（日期/状态/患者姓名筛选）
    │           └── error/{403,404,500}.html
    └── test/java/com/zjsru/sy3/
        ├── Sy3ApplicationTests.java
        ├── AiConsultServiceTests.java             # 桩模型验证 2/4/6/14 条序列与截断
        ├── SecurityAccessTests.java               # 游客/患者/医生三角色矩阵、CSRF、SavedRequest 回跳
        ├── AppointmentTransactionTests.java       # 预约校验、事务回滚、并发抢最后1个号与防重测试
        └── DoctorWorkbenchTests.java              # 双医生数据隔离、默认当日、非法日期不报 500
```

---

## 7. 安全、日志与防 XSS 规范

1. **关键路径结构化日志（SLF4J）**：
   - **登录成功/失败**：记录用户名、角色或失败原因（通过 `AuthenticationSuccessHandler` 与 `AuthenticationFailureHandler` / Spring Security 事件监听，不打印密码）。
   - **预约提交与失败**：记录 `user`、`doctorId`、`visitDate`、`slot`、`scheduleId`、生成预约号或失败原因（含并发冲突）。
   - **预约取消与状态机拦截**：记录 `user`、`appointmentId`、当前状态及回补结果。
   - **AI 问诊调用与失败**：记录 `user`（或 `anonymous`）、`historySize`、发出消息总数、异常信息。
2. **防 XSS**：
   - Thymeleaf 页面展示用户输入（如检索关键词 `keyword`）及服务端数据一律使用 `th:text` / `th:value`，禁止使用非受控 `th:utext`。
   - `ai-consult.html` 中患者消息与 AI 回复经过 `formatAiText()` 前，所有行文本先调用 `escapeHtml()` 转义，再注入结构标签。
3. **敏感配置与仓库安全**：
   - `application.properties` 中采用环境变量占位：`spring.datasource.password=${DB_PASSWORD:root}`、`spring.ai.openai.api-key=${AI_API_KEY:sk-local-placeholder}`。
   - 不提交真实 API Key 或生产密码，提交前检查 `git status` 与 `git diff`。

---

## 8. 分阶段实施计划与测试验收矩阵

### 8.1 分阶段实施顺序

1. **阶段 1：工程骨架与数据库增量脚本**
   - 复制 `jsj2434` 的 `.mvn`、`pom.xml`（改 `artifactId=sy3`）、静态资产与基础结构到 `sy3/`。
   - 编写并执行 `sy3/db/sy3-init.sql`，验证 `mybatis` 库中 `jsj2434` 与 `hospital-registration` 既有测试不受影响。
2. **阶段 2：安全认证（CSRF + SavedRequest）与科室/医生浏览**
   - 实现 `WebAuthConfig`（RBAC 矩阵、CSRF 开启、SavedRequest 回跳、API 401/403 JSON 处理）。
   - 实现首页 `/`（科室展示 + 模糊检索 + 无结果提示）、`/department/{id}`（排序）、`/doctor/{id}`（含友好 404）。
3. **阶段 3：预约挂号、取消状态机与并发防超卖**
   - 实现 `ScheduleMapper` / `AppointmentMapper` 与 `AppointmentServiceImpl`（乐观锁扣减 + 唯一索引兜底 + `@Transactional` 事务回滚 + 取消状态机）。
   - 完成 `/appointment/create`、`/api/appointment/create`、`/appointment/my`、`/api/appointment/cancel` 及页面联调。
4. **阶段 4：医生工作台与 AI 预问诊调优**
   - 实现 `/doctor/workbench`（从 `SecurityContext` 反查医生 ID、日期非法防护、状态与患者姓名筛选）。
   - 调优 `AiConsultService` 提示词（承接上文 + 首轮给建议 + 免责声明仅首轮出现）、补充 `app.ai.demo-mode` 开关与日志。
5. **阶段 5：全量自动化测试与端到端冒烟**
   - 补齐 5 个测试类并执行 `.\mvnw.cmd -B clean test` 全量通过。
   - 启动 8084 端口实跑三角色（游客/患者/医生）与 AI 多轮（如配好 `AI_API_KEY`）冒烟验收，编写 `sy3/README.md` 并更新仓库交接文档。

### 8.2 自动化测试与 PDF 验收判据映射表

| 测试类 | 核心测试用例 | 对应实验验收判据 |
| --- | --- | --- |
| `AiConsultServiceTests` | ① 首次 2 条、1 轮历史 4 条、2 轮历史 6 条；② 20 条截断至最近 12 条（共 14 条）；③ system 与 messages 分离及 prompt 首轮免责限制说明校验 | 第五节：消息序列 2/4/6 条、上限 12 条截断、首轮免责、承接上文 |
| `SecurityAccessTests` | ① 首页 `/` 匿名 200；② 未登录访问 `/department/1`、`/doctor/1` 302 `/login`，登录成功后**自动回跳** `/department/1`；③ POST 登录/预约不带 CSRF 403，带 CSRF 通过；④ `DOCTOR` 访问 `/appointment/my` 或 `/api/appointment/create` 返回 403；⑤ `PATIENT` 访问 `/doctor/workbench` 返回 403；⑥ `demo-mode=false` 时 `/ai-consult` 拦截，开启时仅放行问诊 | 第三、四、六、七节：三角色权限边界、CSRF、登录后回跳原地址、演示开关 |
| `AppointmentTransactionTests` | ① 过去日期/当天/非法时段被拒（code 500）；② 正常预约成功返回 `appointmentNo` 且 `remaining - 1`；③ 重复预约同患者同时段被拒且 `remaining` 不多扣（事务回滚）；④ **双线程并发抢 `remaining=1` 的最后一个号**（使用 `CountDownLatch`）：1 成功 1 失败、`remaining=0`、无负库存；⑤ 取消 `PENDING` 成功且 `remaining + 1`，重复取消或尝试取消 `COMPLETED` 失败 | 第四、八、十节：事务原子性、唯一索引防重、并发防超卖、状态机校验 |
| `DoctorWorkbenchTests` | ① `doctor`（张伟）登录只看到张伟的预约，`doctor2`（李娜）登录只看到李娜的预约，且请求传参伪造 `doctorId` 无效；② 默认展示当日、支持按状态与日期筛选；③ 传入非法日期格式返回空列表 + 提示，不报 500 | 第九节：双医生数据隔离、默认当日、状态筛选、非法日期容错 |
| `Sy3ApplicationTests` | Spring Boot 上下文、MyBatis Mapper 与全量页面基础渲染（含不存在科室/医生 404 页） | 第七、十一节：工程装配与友好错误页面 |
