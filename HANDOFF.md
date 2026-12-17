# HANDOFF.md — 当前交接状态（2026-12-17）

> **读这里** — 最新状态在下面「0-新13」节（zhizhentong 按大作业要求补齐功能模块）。
> 历史章节从「0-新5」起保留供追溯，其中**状态类描述已不再准确**，不要据此操作。

## 总结

- **当前分支**：`main`（2026-12-17 已推送 `origin/main`，含 `c15b29a` zhizhentong 补齐与 `8069953` jsj2434 定时邮件）
- **功能分支**：`feat/ai-consult`（停留在 `82597a1`，与 `origin/feat/ai-consult` 一致，仅留档）
- **区别**：`main` 在 `82597a1`（含 `feat/ai-consult` 全部能力）基础上新增了 [`zhizhentong/`](zhizhentong/)、[`sy3/`](sy3/) 与 jsj2434 的邮件发送实验；`feat/ai-consult` 不含这些
- **推送状态**：`main`、`feat/ai-consult`、`backup/2026-11-10-before-reset` 三个分支均与远端一致

## 0-新13. 本次改动（2026-12-15）：zhizhentong 严格对照大作业要求补齐

按 [`zhizhentong/附件3-4-考核形式及评分标准.docx`](zhizhentong/附件3-4-考核形式及评分标准.docx) 逐项审计原项目，补齐此前缺失的功能模块（已提交 `c15b29a` 并推送）：

- **数据库**：新增 11 张表（`department`、`doctor`、`doctor_schedule`、`visit_evaluation`、`consultation`、`consultation_message`、`sys_role`、`medicine`、`weekly_report`、`shared_resource`、`chat_room_message`），共 28 张；`booking_order` 增加 `doctor_id/doctor_name`；同步 `schema.sql`、`schema-mysql.sql`、`data.sql`、`data-mysql.sql`、`db/zhidao-mysql.sql`。种子排班按 `CURRENT_DATE + 1..7` 生成。
- **患者端**：`/directory` 医院/科室/医生浏览；`/booking` 可选医生并按排班号源预约；`/mine` 预约记录 + 1–5 星就医评价；`/consult` 在线咨询；`/notices` 公告 + 周报；`/services` 聊天室 + 院内资源共享。
- **医生端**：`/doctor` 患者详情新增「AI 辅助诊断」（有 Key 调 LLM，无 Key 规则兜底）与新增病历记录；`/doctor/consultations` 在线咨询回复/关闭；`/doctor/policy` 文案同步。
- **管理端**：`/admin/roles` 角色权限、`/admin/departments` 科室、`/admin/doctors` 医生+排班、`/admin/medicines` 药品 + 概览新增药品图表、`/admin/weekly-reports` 周报、`/admin/resources` 资源、`/admin/chatroom` 聊天室；`/admin/knowledge` 支持 `DISEASE` 疾病知识类型。
- **验证（实跑）**：后端 `mvn.cmd -B -o test` → `Tests run: 331, Failures: 2`：新增 5 个测试类 22 例全过；2 个失败为既有 `AccessGrantServiceTest` 时间敏感用例（种子就诊日期 2026-11 超出当前 30 天调阅窗口，与本次改动无关）。前端 `tsc -b --noEmit` 0 error、`eslint` 0 error（5 个既有 warning）、`vitest run` 35 files / 442 passed、`vite build` 成功。浏览器实测患者/医生/管理员主要新页面与医生预约选择可渲染。
- **文档**：`zhizhentong/docs/19-大作业项目说明书与答辩指南.md` 已更新为 28 表、功能要求逐项对照、四人分工与测试口径；`docs/README.md` 同步。

## 0-新12. 本次改动（2026-12-15）：jsj2434 定时发送邮件

在邮件实验基础上新增**定时发送**（指导书没有此环节，属扩展）：

- **新增 `config/MailScheduleConfig.java`**：`@EnableScheduling` 开启 Spring 调度器；调度器本身无条件开启，但没有任务时不影响启动。
- **新增 `service/ScheduledMailService.java`**：`@ConditionalOnProperty(app.mail.schedule.enabled=true)`，按 cron 调用 `SendEmailService.sendSimpleEmail`。发件人（`spring.mail.username`）或收件人（`app.mail.schedule.to`）缺失时只记 warning 并跳过；发送异常只记 error，不向调度线程抛出。
- **配置**：`application.properties` 新增 `app.mail.schedule.enabled/cron/zone/to/subject/text`，默认 `enabled=false`（避免启动、测试、调试时误发）；cron 默认 `0 0 9 * * *`（每天 09:00，Spring 6 段格式），zone 默认 `Asia/Shanghai`；`subject` / `text` 留空时回退到 Java 中的中文默认值。
- **测试**：新增 `ScheduledMailServiceTest` 4 例——默认主题/正文、缺收件人跳过、缺发件人跳过、发送异常不传播。
- **实跑验证（2026-12-15，本机）**：

  ```
  .\mvnw.cmd -B -Dtest=ScheduledMailServiceTest test
  → Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 / BUILD SUCCESS

  .\mvnw.cmd -B -Dtest=Jsj2434ApplicationTests test
  → Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 / BUILD SUCCESS

  .\mvnw.cmd -B -Dtest=Jsj2434ApplicationTests -Dapp.mail.schedule.enabled=true test
  → Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 / BUILD SUCCESS
  ```

  第三条确认开关打开后 `ScheduledMailService` 能正常装配、cron 占位符能解析。
- **启用方式**：设置 `MAIL_USERNAME` / `MAIL_AUTH_CODE` / `MAIL_SCHEDULE_TO` / `MAIL_SCHEDULE_ENABLED=true`；可选 `MAIL_SCHEDULE_CRON`、`MAIL_SCHEDULE_SUBJECT`、`MAIL_SCHEDULE_TEXT`。
- **未做**：指导书环节三（HTML + 内嵌图 + 附件）、环节四（Thymeleaf 模板验证码邮件）；本次只加定时任务，不改动原有 `SendMailTest` 的真实发信行为。
- **提交状态**：已提交 `8069953` 并推送 `origin/main`。

## 0-新11. 本次改动（2026-12-08）：jsj2434 邮件发送实验 2.1~3.2

按仓库根 [`SpringBoot邮件发送实验指导书.pdf`](SpringBoot邮件发送实验指导书.pdf) 在 `jsj2434` 上做 **Boot 3 适配版**（指导书原版是 Boot 2.7 + `javax.mail`，另建了本地对照子项目 `chapter09/`，只做到 2.3、未入库）。

- **2.1 依赖**：`pom.xml` 新增 `spring-boot-starter-mail`（web/thymeleaf/test 原有）。Boot 3.5.9 传递的是 `org.eclipse.angus:jakarta.mail:2.0.5`，后续环节三/四的 `MimeMessage` 必须用 `jakarta.mail.*`，不能照抄指导书的 `javax.mail.*`。
- **2.3 配置**：`application.properties` 追加 `smtp.qq.com:587` + `default-encoding=UTF-8` + `smtp.auth/starttls.enable/required=true` + 三个超时 + `spring.thymeleaf.cache=false`。**凭证不入库**：`spring.mail.username=${MAIL_USERNAME:}`、`spring.mail.password=${MAIL_AUTH_CODE:}`，未设置时为空串不影响启动。debug 开关保持注释。
- **2.4/2.5 素材**：用根目录 [`email/`](email/) 的 `newyear.png`（真实 PNG，503 KB）与 `元旦放假事宜.txt`（UTF-8）；按用户要求**不复制进模块**，后续环节三用绝对路径 `D:/project/githubclone/web/email/...` 读取，不用 `ClassPathResource`。文件名以用户目录为准（指导书写的是「元旦放假注意事项.txt」）。
- **3.1 服务层**：新增 `service/SendEmailService.java`，`@Autowired JavaMailSenderImpl` + `@Value("${spring.mail.username}") from`，`sendSimpleEmail(to, subject, text)` 用 `SimpleMailMessage`。最终按用户要求**去掉 try/catch**（严格照指导书 3.1 之外，改为异常直接抛出，便于发现失败）。
- **3.2 测试**：新增 `test/.../com/zjsru/mail/SendMailTest.java`，`@SpringBootTest` 注入服务，`@Test sendSimpleMailTest()` 无条件真实发信；主题已改为 `【jsj244褚佳滢202406316102】`；收件人目前是占位符 `String to = "你的收件邮箱@qq.com";`（用户选择先不填，推送后再改）。
- **推送前的安全处理**：曾有一次提交 `82ce453` 含明文授权码，发现后**未推送**即 `git reset --mixed HEAD~1` 撤销（改动保留工作区），授权码按指导书第 9 节改为环境变量占位符；旧提交对象仍在本地 reflog，未做 `gc` 清理，建议用户重新生成授权码。最终推送的两个提交为 `b883770 docs: 添加 SpringBoot 邮件发送实验指导书与素材`（PDF + email/）与 `adebf75 feat(jsj2434): 实现 Spring Boot 邮件发送实验 3.1/3.2`（pom/properties/service/test/工作日志），`git push origin main` 成功，`main` 与 `origin/main` 均为 `adebf75`。`sy3.zip` 与任务无关未提交。
- **实跑验证**：改代码后 `.\mvnw.cmd -B -o clean test` 曾为 **Tests run: 36, Failures: 0, Errors: 0, Skipped: 1**（安全阀时期）；改成严格发信版并清空凭证后，全量测试因 `SendMailTest` 认证失败会红，**推送前只跑了 `clean test-compile`（BUILD SUCCESS）**，未执行发信。真实发信需设置 `MAIL_USERNAME` / `MAIL_AUTH_CODE` 并把收件人占位符换成自己的邮箱；收件人与发件人可以是同一邮箱，535 认证失败与是否同一地址无关，只与授权码/邮箱是否匹配、SMTP 是否开启有关。
- **未做**：指导书环节三（复杂邮件：HTML + 内嵌图 + 附件）、环节四（Thymeleaf 模板验证码邮件）、三个测试全部成功并收到三封邮件的完成标准、实验报告。
- **README 同步**：首屏分支改为 `main`、主项目表加邮件模块、运行说明补邮件测试前置条件、其他项目加 `chapter09/`、仓库内容加 PDF 与 `email/`、测试数 35→36。

## 0-新10. 本次改动（2026-12-04 同步）：sy3 科室链接 + 智诊通医生摘要/知识库

- **`sy3/`**：`AiConsultController` 下发科室白名单 map（含别名，如「神经内科→神经科」；库里没有的「急诊科」不生成链接），`ai-consult.html` 用服务端白名单 + 转义文本把 AI 回答里的科室名渲染成 `/department/{id}` 链接，并去掉 `**` markdown 标记；`Sy3ApplicationTests` 新增白名单映射用例。新增 `sy3/实验三_综合实验报告.docx`（约 6000 字，20 张真实截图，报告只写已实现内容）。
- **`zhizhentong/`**：
  - 医生摘要分享从 501 占位改为真实实现：一次性 token（`doctor_brief_token` 表，存哈希、用后即废、留痕 IP/UA）、`DoctorBriefService`/`DoctorBriefTokenMapper`/`BriefTokenView`/`DoctorBriefView`，患者端签发、医生端凭 token 只读脱敏摘要；无效 token 返回 404/40401。
  - 知识库管理落地：`KnowledgeDoc` 实体与 Mapper/Service、`KnowledgeAdminController` CRUD、`KnowledgeDocRequest`/`KnowledgeDocView`，`Bm25Search`/`KnowledgeBase` 支持文档索引与检索；前端新增管理页与医生摘要页/就诊摘要分享入口，`api.ts` 补接口封装。
  - 数据库：新增 `zhizhentong/db/zhidao-mysql.sql`（整库 MySQL dump，44 KB）；`schema.sql` / `schema-mysql.sql` / `data.sql` / `data-mysql.sql` 补新表与种子，MySQL profile 的 `data-locations` 改为 `classpath:data-mysql.sql`。
  - 文档：`docs/README.md` 补 `17`/`18`/`19` 三份文档索引，新增 `19-大作业项目说明书与答辩指南.md`。
- **实跑验证（2026-12-04，本机）**：
  ```
  sy3                 .\mvnw.cmd -B clean test        → Tests run: 20, Failures: 0 / BUILD SUCCESS
  zhizhentong/backend mvn -f pom.xml test（JDK 17）    → Tests run: 309, Failures: 0 / BUILD SUCCESS
  zhizhentong/frontend pnpm test                      → 35 files, 442 tests passed
                        pnpm typecheck / pnpm lint    → 均退出码 0（lint 5 个既有 warning，0 error）
  ```
- **未纳入提交**：根目录 `sy3.zip`（1.1 MB 本地打包副本），留在工作区不入库。

## 0-新9. 本次改动（2026-12-02）：新增综合实验子项目 `sy3/`

- **项目定位与端口**：基于 `jsj2434/` 演进的独立 Maven 子项目（`com.zjsru:sy3`，端口 **`8084`**），实现《智能预问诊与门诊预约挂号》综合实验全部要求，不修改 `jsj2434/` 与 `hospital-registration/`。技术栈：Spring Boot 3.5.9 · Java 21 · MyBatis 3.0.5 · Spring Security 6（数据库 RBAC + 开启 CSRF + `SavedRequest` 回跳）· Spring AI 1.1.2（OpenAI 兼容协议）· Thymeleaf + Vue 3（CDN）+ 离线 Material Design 资产。
- **核心能力**：
  - **多轮智能预问诊与动态模型配置**：`/ai-consult`、`/api/public/ai/consult` 支持携带最近 12 条历史多轮追问；`/ai-settings`、`/api/llm-config/**` 支持前端动态配置网关 URL、模型名与 API Key（支持预设、拉取模型、连接测试与 `localStorage` 静默同步）。
  - **科室浏览与医生排班**：首页 `/` 科室浏览与关键词模糊检索、`/department/{id}` 科室医生列表（按职称/剩余号源排序）、`/doctor/{id}` 医生详情与未来出诊排班。
  - **并发防超卖挂号与取消**：`sy3_schedule`（含 `CHECK (remaining >= 0 AND remaining <= total)`）+ `sy3_appointment`（存储生成列 `active_flag` + 联合唯一索引 `uk_active_patient_slot` 防止同一患者重复抢号，同时支持取消后号源回补与重约）。
  - **医生工作台数据隔离**：`/doctor/workbench`、`/api/doctor/appointments` 按登录医生身份隔离（`doctor` 绑定张伟、`doctor2` 绑定李娜，另有 `patient` / `patient2` / `admin`，统一密码 `1234`）。
- **数据库增量脚本**：[`sy3/db/sy3-init.sql`](sy3/db/sy3-init.sql) 复用本地 MySQL 8 `mybatis` 库，幂等增量补列及新建 `sy3_schedule` / `sy3_appointment` 与种子数据，不 `DROP`、不破坏 `jsj2434` 与 `hospital-registration` 既有数据。
- **实跑验证（ASUS 本机，2026-12-02）**：

  ```powershell
  cd D:\project\githubclone\web\sy3
  $env:JAVA_HOME = 'D:\pc\.jdks\graalvm-jdk-21.0.7'
  .\mvnw.cmd -B clean test
  → Tests run: 19, Failures: 0, Errors: 0, Skipped: 0 / BUILD SUCCESS
  ```

  分测试类：`AiConsultServiceTests` 3 / `AppointmentTransactionTests` 3 / `DoctorWorkbenchTests` 3 / `LlmConfigTests` 3 / `SecurityAccessTests` 5 / `Sy3ApplicationTests` 2。
- **入库文件数**：`sy3/` 共 **83 个**源码、配置与文档文件（`target/` 与 `.mvn/wrapper/maven-wrapper.jar` 已由 `.gitignore` 排除）。

## 0-新8. 本次改动（2026-12-02）：迁入智诊通大作业（`zhizhentong/`）

- **迁移方式**：按方案 1（`git archive` 干净快照，不带旧提交历史）将 `dessert28/zhidao` 分支 `homework/spring-ai-adapter`（提交 `5a1e0b4`）迁入本仓库 `main` 分支的 [`zhizhentong/`](zhizhentong/) 目录（提交 `e96cd3a`）。
- **文件校验**：排除 `zhizhentong/.gitignore` 本身忽略的 15 个 `ppt/智诊通答辩/.cache/` 缓存文件后，共迁入 **448 个文件**，Python UTF-8 逐路径比对与源分支 1:1 一致（`missing=0, extra=0`），中文文件名均正常；工作区原有未跟踪的 `sy3/` 未受影响。
- **源仓库清理**：在 `web` `main` 推送 `origin/main` 校验一致后，删除 `zhidao` 仓库中的本地与远端 `homework/spring-ai-adapter` 分支（仅保留 `master`）。

## 0-新7. 本次改动（2026-12-02）：分支全部上云 + JDK 路径修正

- **上云结果**：远端 `origin` 现有 3 个分支全部与本地一致 —— `main`、`feat/ai-consult`、`backup/2026-11-10-before-reset`。`feat/ai-consult` 首次建立 upstream（`git push -u`），随后用 `git merge --ff-only` 快进并入 `main`（`2aef7a9` → `1eb3605`，无合并提交），两个分支再一起推送。
- **修掉一个会挂的坑**：`jsj2434/src/main/java/com/zjsru/service/DataBaseUserDetailsService.java` 长期**未被 git 跟踪**，而 `SecurityConfigTests` 注入的 `UserDetailsService` bean 唯一来源就是这个类。若只推原有 4 个提交，干净检出必定因缺 bean 测试失败。已补提交（`5dbf04f`）。
- **实跑验证（ASUS 本机，2026-12-02）**：

  ```
  cd D:\project\githubclone\web\jsj2434
  $env:JAVA_HOME = 'D:\pc\.jdks\graalvm-jdk-21.0.7'
  .\mvnw.cmd -B clean test
  → Tests run: 35, Failures: 0, Errors: 0, Skipped: 0 / BUILD SUCCESS
  ```

  分测试类：AiConsultController 5 / AiConsultSecurity 2 / AiConsultService 5 / DepartmentModule 7 / Jsj2434Application 1 / SecurityConfig 15。
- **`.gitignore` 新增排除**：`zero-one-his2607-v1.0.0/`（1.2G）、`zero-one-his2607-v1.0.0.7z`（580M）、`jsj2434.zip`；根目录三份课程 PDF 与 `1201/` 内同名文件 md5 完全相同，只保留 `1201/` 中的副本。GitHub 单文件 100MB 上限下这些本来也推不上去。
- **`1201/` 已入库**（63 个文件）：`javaweb.sql`、整棵项目副本、`jsj2434.rar`、`util/` 与三份课程 PDF；副本内的 `target/`、`.idea/` 由其自带 `.gitignore` 挡住。注意 `1201/jsj2434/jsj2434/` 与 `jsj2434/` 内容重复，属有意留档，不要当代码主线改。
- **JDK 路径修正**：AGENTS.md 第 2 节原先写「本机 `D:\project\.jdks\...`、主开发机 `D:\pc\.jdks\...`」，恰好写反，且 `D:\project\.jdks` 在本机根本不存在。已统一为 **ASUS 本机（`LAPTOP-FM427Q8Q`）= `D:\pc\.jdks\graalvm-jdk-21.0.7`**，并把 `jsj2434` 的期望测试数从过时的 `Tests run: 1` 改为 `35`。

## 0-新6. 本次改动（2026-12-01）：智能问诊接入 + 多轮对话（功能分支 `feat/ai-consult`）

按用户提供的《单轮对话问题解决.pdf》《多轮对话改造.pdf》和 `ai-consult.html`，在 `jsj2434` 上落地智能预问诊：修复 `出错了：undefined` 的前后端契约问题，并实现前端回传 history 的多轮追问。

**可回退落点**：改造前从 `main` 新建分支 **`feat/ai-consult`**，`main` 保持 2026-11-24 状态（最新提交 `2aef7a9`），**未推送**。仓库根用户提供的 `单轮对话问题解决.pdf` / `多轮对话改造.pdf` / `ai-consult.html` 未改动，只是参考材料。

- **构建层**：`pom.xml` 父版本 Boot 4.0.8 → **3.5.9**，webmvc starter/test → `starter-web` / `starter-test`，Lombok `annotationProcessor` → `provided`，MyBatis starter 4.0.1 → 3.0.5，新增 `spring-ai-starter-model-openai:1.1.2`；`application.properties` 新增 `spring.ai.openai.api-key=${AI_API_KEY:sk-local-placeholder}`、`base-url=https://www.anzhiyu.com`、`chat.options.model=${AI_MODEL:deepseek-v4.1-flash-1017}`。用户提供的网关是 **OpenAI 兼容协议**，只允许 `deepseek-v4.1-flash-1017`（`qwen-plus` 返回 `API_KEY_MODEL_NOT_ALLOWED`），故未采用指导书里的 DashScope starter。占位 Key 保证无 Key 也能编译/测试。
- **代码层**：新增 `domain/Result.java`（从 `bak/jsj2434-20261103-100731` 恢复）、`service/ChatTurn.java`、`service/AiConsultService.java`（单轮重载 + `.system()`/`.messages()` 拼装 + 最近 12 条截断）、`controller/AiConsultController.java`（页面 + POST/GET 接口 + 局部 `@ExceptionHandler`）；`WebAuthConfig` 放行 `/ai-consult` 与 `/api/public/**`，CSRF 仍关闭。
- **模板**：新增 `templates/ai-consult.html`，基于用户给的参考文件；补 CSRF meta + fetch 请求头、先取文本再解析响应、`json.msg || json.error || HTTP` 兜底、错误轮次不进历史、`.slice(-12)` 与后端对齐，返回首页链接由不存在的 `/dashboard` 改为 `/`。
- **测试**：Boot 3 的 `AutoConfigureMockMvc` 导入包变更；`SecurityConfigTests` 两条重定向断言改为 `redirectedUrlPattern("**/login")`（Boot 3.5 输出绝对 URL，Boot 4 输出相对 URL，语义不变）。新增 3 个测试类共 12 个用例，全部用桩 `ChatModel`，不调远端网关。

### 实跑验证（2026-12-01，本机）

```
改造前基线：Boot 4.0.8，Tests run: 23, Failures: 0 / BUILD SUCCESS
改造后全量：.\mvnw.cmd -B -o clean test → Tests run: 35, Failures: 0, Errors: 0 / BUILD SUCCESS
冒烟（8080 被别的 java 进程占用，故用 --server.port=8083）：
  GET  /ai-consult                       → HTTP 200，含 CSRF meta
  POST /api/public/ai/consult {"symptom":""} → {"code":500,"msg":"症状描述不能为空","data":null}
  POST 带症状（无 Key）→ {"code":500,"msg":"AI 服务调用失败：HTTP 401 ...","data":null}
```

无 Key 的错误也返回 `Result` 结构，证明前端不会再读到 `undefined`。冒烟实例已停止，8083 已释放。

### 真实网关三轮实测（2026-12-01，用用户提供的 Key）

Key 只在启动进程的环境变量 `AI_API_KEY` 中使用，**未写入任何仓库文件**，测试后已清理临时文件。

| 轮次 | 请求 | 模型返回（摘录） |
| --- | --- | --- |
| 1 | 头痛发烧三天，该看什么科？history=[] | 「请问您的年龄？另外，除了头痛发烧，有没有脖子发硬、恶心呕吐或身上起皮疹？」→ 首轮按提示词先追问，不给科室 |
| 2 | 没有咳嗽，但有点恶心；带上第 1 轮 history | 「了解，还有点恶心。还想确认两点：您的年龄是多少？另外有没有脖子发硬、低头困难的情况？」→ 承接上文，未把首轮信息当新问题 |
| 3 | 28 岁、无脖子发硬、无皮疹；带上前 2 轮 history | 给出「发热门诊或感染科 / 神经内科」+ 就医注意事项 + 「本建议仅供参考，不能替代医生诊断」 |

三轮均 `{"code":200,...}`，证明 `.messages()` 拼装、角色区分和「先追问后建议」在真实模型上生效。切换为 OpenAI 兼容 starter 后复跑全量仍为 **35/35 / BUILD SUCCESS**。

### 回退步骤

1. 一键回退到改造前：在仓库根执行 `git checkout main`（所有改动都在 `feat/ai-consult` 分支且已提交，切回 main 即整树恢复；未推送，不影响远端）。
2. 再次启用：`git checkout feat/ai-consult`。
3. 若只想撤回其中一类改动，可按提交拆分处理；根目录下用户提供的三个参考文件不在提交内，不会被回退影响。

### 风险与待办

1. `/api/public/**` 匿名可调且 CSRF 关闭，任何人都能消耗模型网关额度；交付前必须加认证/限流或恢复 token 校验（材料里的「临时放行」只适合演示）。
2. Boot 降级影响全项目：Security 7 → 6、MyBatis starter 4.0.1 → 3.0.5，已跑通 35 测试但换环境需重新验证。
3. Vue 3 仍走 CDN，问诊页需要联网才能交互（项目其余页面全离线）；失败时有明确提示而非白屏。
4. 真实模型链路已用用户提供的 Key 验证通过（见上表）；但该 Key 只在测试进程中使用，换机器/重启后需在环境变量里重新设置 `AI_API_KEY`，否则会退回占位值并报 401。若网关模型权限变化，用 `AI_MODEL` 覆盖模型名。

## 一句话现状

主项目是 **`jsj2434/`**，其余工程已归档到 `archive/`；**`hospital-registration/`** 是 2026-11-13 新增的实验二独立子项目（:8082，39 测试，已提交推送，详见其自身文档）。
**2026-11-17 在 jsj2434 补全 Spring Security 7 认证改造**；**2026-11-20 把认证来源换成老师给的 1117 样本 `sys_user` 三表**；**2026-11-24 登录统一到 Spring Security，并抽取三角色公共页头**。**2026-12-01 在分支 `feat/ai-consult` 接入智能问诊（Boot 降到 3.5.9，测试 35/35）**。前两批已由 `dada1ba` / `d9ab55b` 提交推送，最后一批见 0-新5；智能问诊批次仅本地提交、未推送，回退见 0-新6。

## 0-新5. 本次改动（2026-11-24 晚）：统一三角色页面导航

- 新增 `templates/fragments/appbar.html`：公共 `head(title)` 与统一页头「医院信息管理」；导航含医生列表、条件查询、科室与医生（所有登录角色）、用户管理（仅 ADMIN）、当前用户名与退出登录。
- 新增 `controller/NavigationAdvice.java`（`@ControllerAdvice` + `@ModelAttribute`）：把 `navRole` / `navUsername` 注入所有页面模型。项目未引 `thymeleaf-extras-springsecurity`，模板用普通 `th:if` 按角色显示。
- 改造 `index.html`、`main.html`、`doctorList.html`、`doctorQuery.html`、`departmentList.html`、`login.html`、`error/403.html`：接入 fragment，隐藏旧「我的网站 / My Site」品牌与营销首页卡片，统一站点文案。
- 实跑 `cd jsj2434; $env:JAVA_HOME='D:\pc\.jdks\graalvm-jdk-21.0.7'; .\mvnw.cmd -B -o clean test` → Tests run: 23, Failures: 0, Errors: 0 / BUILD SUCCESS；三角色导航冒烟结果见 `.workbuddy/memory/2026-11-24.md`。
- 本批改动在 2026-11-24 的 GitHub 同步中提交并推送（提交哈希见 `git log`）。仓库内大文件与构建产物未纳入提交。

## 0-新4. 本次改动（2026-11-24）：登录统一到 Spring Security

- 按用户提供的 `AirPortal-1795488011760/UserMapper.java|xml` 接入认证：`UserMapper` 增加 `findByUsername` / `findRolesByUserId`；用其合法 MyBatis XML 替换误提交的空 `<beans>` 文件（该文件会让 `sqlSessionFactory` 解析失败、应用起不来）；`Users` 增加 `Boolean status` 映射 `enabled as status`。
- `DataBaseUserDeatilsService` 从 `JdbcTemplate` 改为注入 `UserMapper`；角色三表联查把 `r.name` 别名为 `username`，服务层拼 `ROLE_` 前缀；禁用判断 `!Boolean.TRUE.equals(status)`。类名保留原拼写以免改到配置与测试引用。
- 登录页地址从 `/toLogin` 改为 `/login`（`/toLogin` 保留兼容）；失败/注销跳 `/login?error`、`/login?logout`；删除 `UserService.login` / `UserServiceImpl.login` 的 `admin/123` 判断和 `/logout2` 提示页，模板链接同步改为 `/login`、`/logout`。
- 实跑 `cd jsj2434; $env:JAVA_HOME='D:\pc\.jdks\graalvm-jdk-21.0.7'; .\mvnw.cmd -B clean test` → Tests run: 23, Failures: 0, Errors: 0 / BUILD SUCCESS；`spring-boot:run` 冒烟：`/login`、`/toLogin` 均 200，未登录跳 `/login`，三种账号按角色跳转，注销回 `/login?logout`；临时实例已停止。`jsj2434/README.md` 已同步账号/测试数/路由。
- 改动已由 `dada1ba`（代码）与 `d9ab55b`（文档）提交推送。注意从 `jsj2434/` 目录执行 Maven，否则 `.mvn/maven.config` 的相对 `--settings` 找不到。

## 0-新3. 本次改动（2026-11-20）：jsj2434 接入 1117 样本的数据库认证

老师新给的 `1117/` 样本包含 `sys_user` / `sys_role` / `sys_user_role` 三张 RBAC 表（导出 SQL + 一份 `jsj2434` 旧快照）。核对结果：

- `mybatis` 库里**三张表已存在**，结构与样本一致（`utf8mb3`、唯一键、外键），账号 `admin`/`doctor`/`patient`、角色 `ADMIN`/`DOCTOR`/`PATIENT`、绑定 `1→1 / 2→2 / 3→3` 均已就位；
- 样本密码哈希实测对应明文 **`1234`**（对 `123` 全部不匹配），这是本次最容易被忽略的坑；
- 1117 的 Java 源码是旧快照（登录仍硬编码 `admin/123`），**没有任何 Security 配置**，真正可用的是三表数据模型。

据此改动：

- **`service/DataBaseUserDeatilsService.java`（空类 → 实现）**：`implements UserDetailsService`，用 `JdbcTemplate` 查 `sys_user`（含 `enabled`）与 `sys_user_role → sys_role`，返回 `User.withUsername(...).roles(...).disabled(!enabled)`；查不到用户抛 `UsernameNotFoundException`，不区分「账号不存在」与「密码错误」。
- **`config/WebAuthConfig.java`**：删除 `InMemoryUserDetailsManager` Bean，只保留 `BCryptPasswordEncoder` 与 `SecurityFilterChain`；由 Spring Security 自动装配 `DaoAuthenticationProvider`，避免容器里出现两个 `UserDetailsService`。
- **`controller/UserController.java`**：删除与过滤器冲突的 `/login`、`/logout` 方法（Security 已接管）；`/toLogin` 读取 `?error` / `?logout` 并翻译成页面提示，失败不再只是 URL 变化。
- **`pom.xml`**：按样本补 `spring-security-test`（本地 `7.0.7` 已缓存）。**未加** `thymeleaf-extras-springsecurity6`：本地仓库没有、与 Security 7 的兼容性未验证，页面暂未使用 `sec:` 标签。
- **`SecurityConfigTests.java`**：登录密码 `123` → `1234`；新增 6 个用例（`doctor` 数据库账号可登录、旧明文 `123` 被拒、未知账号被拒、登录页 error/logout 提示、userdata 角色映射、未知用户抛异常）。
- **`db/rbac-auth.sql`（新增，仓库根）**：按样本重建的幂等建表脚本，只把 `DROP TABLE` 改成 `CREATE TABLE IF NOT EXISTS`、跳过样本里 `id=4` 的空名脏角色；**未执行**，因为库里三表已存在，留作重装环境用。

### 实跑验证（本机 2026-11-20）

```
cd D:\project\githubclone\web\jsj2434
$env:JAVA_HOME = 'D:\pc\.jdks\graalvm-jdk-21.0.7'
.\mvnw.cmd -B -o clean test
→ Tests run: 20, Failures: 0, Errors: 0, Skipped: 0 / BUILD SUCCESS
```

`admin/1234` 能登录成功本身就是证据：旧的内存用户密码是 `123`，BCrypt 校验 `1234` 必然失败；现在 `doctor/1234` 也能登录，说明认证确实落到 `sys_user`。

### 风险 / 需知

1. **登录密码从 `123` 变成 `1234`**，账号为 `admin` / `doctor` / `patient`。旧的 `admin/123` 会失败。
2. 角色已参与授权（2026-11-20 追加）：`ADMIN` 可进用户管理；`ADMIN`/`DOCTOR` 可做医生增改；三种角色都可浏览科室与医生列表。登录后按角色跳转：`ADMIN → /selectAllUsers`、`DOCTOR → /doctorList`、`PATIENT → /departmentList`。
3. `UserService.login` 的硬编码判断、`UserController` 已删除的 `/login` 逻辑不再被调用；按 AGENTS 红线未删 `UserServiceImpl.login`。
4. `hospital-registration` 未受影响：它继续用 `tb_users` / `doctor_info`，39 个测试基线不变。

## 0-新. 本次改动（2026-11-17）：jsj2434 Spring Security 改造

接手时 `jsj2434` 的 `config/WebAuthConfig.java` 是**未写完的骨架**（`User.builder()` 处断掉，无法编译），`pom.xml` 已加 `spring-boot-starter-security`、`application.properties` 已加明文 `spring.security.user.*`，处于半成品状态。本次补全为真正可用的 Security：

- **`config/WebAuthConfig.java`（补全）**：`@EnableWebSecurity` + 三个 Bean —— `BCryptPasswordEncoder`、`InMemoryUserDetailsManager`（内存用户 `admin/123`，BCrypt 加密）、`SecurityFilterChain`。
  - 放行：`/`、`/toLogin`、`/login`、`/css/**`、`/vendor/**`、`/webjars/**`、`/favicon.ico`、`/error`；其余 `anyRequest().authenticated()`。
  - `formLogin`：loginPage `/toLogin`、processingUrl `/login`（字段 `username`/`password`）、success `/selectAllUsers`、failure `/toLogin?error`；`logout`：`/logout` → `/toLogin?logout`；CSRF 关闭（登录模板无 token）。
- **`application.properties`**：移除 `spring.security.user.name/password`（与自定义 UserDetailsService 冲突且误导），改为注释说明。
- **`DepartmentModuleTests.java`**：加 `@AutoConfigureMockMvc(addFilters = false)` —— 该类只测业务契约，不让 Security 拦截（**未改任何断言**）。
- **`SecurityConfigTests.java`（新增，6 个测试）**：走真实过滤器链，覆盖公开页、未登录重定向、登录成功/失败、带会话访问受保护路由、注销失效。
- **`jsj2434/README.md`**：技术栈、测试数（8→14）、`/login` 与 `/logout` 路由、说明同步。

### 实跑验证（本机 2026-11-17）

```
cd D:\project\githubclone\web\jsj2434
$env:JAVA_HOME = 'D:\pc\.jdks\graalvm-jdk-21.0.7'
.\mvnw.cmd -B -o clean test
→ Tests run: 14, Failures: 0, Errors: 0, Skipped: 0 / BUILD SUCCESS
```

改造前同命令为 **Tests run: 8, Failures: 4**（4 个 Department MockMvc 测试被 401 拦截）；补全后 14/14 通过。

### 行为变化 / 风险（需知）

1. **全站（除公开页）现在需要登录**，未登录访问业务路由 302 到 `/toLogin` —— 与旧版「随便访问」不同，属改造预期。
2. **`/logout` 行为被覆盖**：旧的 GET `/logout` 返回假「张三」JSON，现在被 Security LogoutFilter 前置拦截，销毁会话并重定向 `/toLogin?logout`。`UserController.logout()` 同名方法不再生效（源码保留未删）。
3. `UserServiceImpl.login` 的硬编码 `admin/123` 判断、`UserController.login` 仍是死代码；按 AGENTS 红线不删历史演示代码，仅注明。
4. CSRF 关闭（课程演示口径）；若将来上 CSRF 需给 `login.html` 表单加 token。
5. 改动已由 `dada1ba` / `d9ab55b` 提交推送；按 AGENTS 第 5 节提交前先 `git status` 确认无 `target/`、IDE 状态。
6. 工作区里的 `jsj2434/domain/Users.java`（新增 `private String id;`）**非本次改造内容**，本会话未修改该文件，提交时请单独甄别归属。另有根目录下 `hospital-registration.zip`、`zero-one-his2607*` 等未跟踪文件，与本次无关。

## 0. 本次改动（2026-11-10）：Department 模块

按用户提供的截图新增「科室 + 医生」一对多关联查询。截图中是 `Department.java` / `DepartmentMapper.java` / `DepartmentMapper.xml`（`<resultMap>` + `<collection>`），**这套代码原本在仓库里完全不存在**，属新增而非回退。

### 0.1 新增文件

| 文件 | 作用 |
| --- | --- |
| `domain/Department.java` | `id`/`deptName`/`location`/`deptPhone`/`List<Doctor> doctorList` |
| `mapper/DepartmentMapper.java` | `queryAllDepartments()`、`queryDepartmentInfoAndDoctorsByDeptId(@Param("deptId"))` |
| `resources/mapper/DepartmentMapper.xml` | `<resultMap>` + `<collection notNullColumn="doctor_id">`，`doctor_department LEFT JOIN doctor_info` |
| `service/DepartmentService.java` / `DepartmentServiceImpl.java` | 传参守卫：`deptId == null` 直接返回 `null` |
| `controller/DepartmentController.java` | `/queryDepartmentInfoAndDoctorsByDeptId`（JSON）、`/departmentList`（页面） |
| `templates/departmentList.html` | 每个科室一张卡片 + 该科室医生表格，空科室显示「该科室暂无医生」 |
| `test/.../DepartmentModuleTests.java` | 7 个测试 |

### 0.2 修改文件

| 文件 | 改动 |
| --- | --- |
| `domain/Doctor.java` | 追加 `Integer departmentId`、`Department dept`（原 6 个字段与 `department` 文本列**未动**，避免断既有模板） |
| `mybatis.sql` | `doctor_department` 加 `dept_phone` 列 + 6 条科室种子数据；`doctor_info` 后追加按 `department` 文本回填 `department_id` 的 `UPDATE` |
| `templates/doctorList.html`、`doctorQuery.html` | 导航加「科室与医生」入口 |
| `jsj2434/README.md` | 路由表、代码结构、测试数、说明同步 |

### 0.3 实跑验证（本机，2026-11-10）

```
cd D:\project\githubclone\web\jsj2434
$env:JAVA_HOME = 'D:\pc\.jdks\graalvm-jdk-21.0.7'
.\mvnw.cmd -B clean test
→ Tests run: 8, Failures: 0, Errors: 0, Skipped: 0 / BUILD SUCCESS
```

`spring-boot:run` 冒烟：`/departmentList` 200 渲染 6 个科室 8 名医生（儿科 3 人）；`/queryDepartmentInfoAndDoctorsByDeptId?deptId=1` 返回嵌套 JSON；`deptId=9999` 与不传 `deptId` 均 200 空正文（**不 500**）；`/`、`/toLogin`、`/doctorList`、`/queryAllDoctors` 未受影响。测试用的临时科室已自动清理，`doctor_department` 回到 6 行。

### 0.4 两个实现坑（已修）

1. `queryAllDepartments` 用 `resultType` 自动映射时，`dept_name`/`dept_phone` 下划线列**装不上驼峰属性**，`deptName`/`deptPhone` 会是 `null`。已在 SQL 里改成显式别名。
2. `LEFT JOIN` 在「科室没有医生」时会产出一行 doc 列全 NULL 的记录，MyBatis 会把它当成一条**字段全 null 的 Doctor**，导致 `doctorList.size() == 1`、模板空状态判断失效。已用 `<collection notNullColumn="doctor_id">` 挡住，并补了回归测试。

### 0.5 数据库变更（需要手动同步）

`mybatis.sql` 已更新，但本机库是**直接 ALTER + INSERT + UPDATE** 落地的。换机器或用旧库时，只重导 `mybatis.sql` 会 `DROP` 重建全部 40 张表，要动生产数据请单独执行等价的三条 SQL（`ALTER TABLE ... ADD COLUMN dept_phone`、科室 `INSERT`、`department_id` 回填 `UPDATE`）。

## 1. 上一次整理（2026-11-09）

按用户要求「以 jsj2434 为主项目，其余归档」，完成了以下改动。

### 1.1 归档（`git mv`，历史保留）

| 原路径 | 新路径 |
| --- | --- |
| `demo/` | `archive/demo/` |
| `shiyan2/` | `archive/shiyan2/` |
| `Test34/` | `archive/Test34/` |
| `sy1/` | `archive/sy1/` |
| `material-design-style-pack/` + `material-design-style-pack.zip` | `archive/` 下同名 |

全部 67 项在 `git status` 中显示为 `R`（重命名），`git log --follow` 可追溯历史。**没有改写任何已推送历史。**

未移动：`bak/`（自带只读规则，且是回滚依据，移动会破坏文档路径）、`mybatis.sql`（主项目要用，留在根）、`demo.zip` / `jsj2434.rar` / `LICENSE`（AGENTS 硬红线）。

### 1.2 清理

- 删除根目录 `实验报告模板.doc` —— 与 `archive/shiyan2/实验报告模板.doc` 哈希完全相同（当年因文件被占用删不掉，本轮 ACL 修复后成功删除）。
- 删除 `archive/shiyan2/addGoods.html.png`（1.53 MB）—— 与 `goodsList.html.png` 重复，README 只引用后者。
- `git rm --cached archive/sy1/sy1.csproj.user` —— IDE 状态文件，本地保留，`.gitignore` 已覆盖 `*.user`。

### 1.3 文档

- 根 `README.md` 重写：首屏即 jsj2434，归档工程压缩成一张表。
- `AGENTS.md`：更新路径、JDK 路径、远端地址；补记本机与主开发机的 JDK 路径差异。
- `jsj2434/README.md`：修正指向归档目录的相对链接。

## 2. 环境事实（2026-11-10 实测，修正此前错误）

历次文档里的环境描述与实际不符，本节为**当前实机**核实结果（本机即主开发机：**ASUS TUF Gaming F16，hostname `LAPTOP-FM427Q8Q`**）：

| 项 | 旧说法 | 实测（2026-11-10） |
| --- | --- | --- |
| JDK 路径 | 本机为 `D:\project\.jdks\` | **实为 `D:\pc\.jdks\graalvm-jdk-21.0.7`**（另有 `graalvm-jdk-17.0.12`）；`D:\project\.jdks` 不存在 |
| PATH 上的 java | 无 `java` | **有，但是 JDK 15.0.1**（`C:\Program Files\Common Files\Oracle\Java\javapath\java.exe`），跑 Boot 4 会失败。`$env:JAVA_HOME` 默认**为空**，必须每次显式设置 |
| 远端 | HTTPS，无凭据时失败 | 目前 `origin` 为 `git@github.com:dessert28/web.git`（SSH），可直接 fetch/push |
| Maven 缓存 | 无 Spring Boot 依赖 | 已有缓存，离线可构建 |
| 建表 | 曾称「启动时自动执行 mybatis.sql」 | **仍为错**。`application.properties` 无 `spring.sql.init.*`，必须手工导入根 `mybatis.sql`；库名是 `mybatis` |
| PowerShell | 未记录 | 本机为 **PowerShell 5.1**（无 `pwsh`）；`System.Drawing.Rectangle` 需用 `[System.Drawing.Rectangle]::new(...)` 而非 `New-Object` |

## 3. 提交状态与待办

本次整理的改动**已在工作区完成，尚未提交、未推送**。

接手后如果要落地，建议按 AGENTS.md 第 5 节分两笔提交：

| # | 提交信息 | 内容 |
| --- | --- | --- |
| A | `chore: archive the practice projects under archive/` | 67 项 `git mv` + 删除重复文件 + 取消跟踪 `sy1.csproj.user` |
| B | `docs: make jsj2434 the main project and refresh handoff` | `README.md`、`AGENTS.md`、`HANDOFF.md`、`jsj2434/README.md` |

> 提交前注意：本会话的沙箱**拦截对 `.git` 的写入**（`Unable to create '.git/index.lock': Permission denied`），即使 `.git` 的 ACL 已修好也如此。所有 `git mv` / `git rm` / `git commit` 都必须在**放开权限的执行**或用户自己的终端里完成。

## 4. 已知问题（只记录，未顺手修改）

按 AGENTS 第 6 节，以下问题**不在本次整理范围内**：

1. **测试覆盖仍然偏薄**：`jsj2434` 现有 8 个测试，其中 7 个只覆盖新增的 Department 模块；**User 与 Doctor 的全部路由依旧零自动化覆盖**，改动只能靠人工验证。这是仓库最大的质量风险。`archive/demo`、`archive/shiyan2` 各仍只有 1 个 `contextLoads`，`archive/Test34` 无测试。
2. **`archive/sy1` 无法构建**：ASP.NET 4.7.2 空模板，需 Windows + VS/MSBuild，本仓库没有构建路径。
3. **课程遗留行为**（按 AGENTS 红线第 6 条保留现状）：登录不写 session、`/logout` 返回假的「张三」JSON、密码明文比较与存储、数据源 `root/root` 写在配置文件里。
4. **`bak/` 体积**：55 个文件、约 1.79 MB，是仓库最大体积项之一。是否长期保留待用户决定，本轮未动。
5. **`archive/login-demo/`**：2026-11-09 在仓库根发现一个**未被 git 跟踪**的目录，整棵树 **0 个文件**、53 个空目录（`.idea`、`.mvn/wrapper`、`db`、`_recon`、`_run`、`src/main/java/com/example/logindemo/{config,security,user,web}`、`target/` 等），来源不明。按用户要求「所有东西都留着」，已移入 `archive/login-demo/` 并以 `README.md` + `.gitkeep` 留档（Git 不跟踪空目录，故目录结构本身无法入库）。
6. **`DoctorController.queryDoctorById` 用裸 `int id`**：不传参数实际返回 **500**（此前记为 400），因为 `int` 无法接受缺参。新增的 `DepartmentController` 已改用包装类型 `Integer` + `required = false` 规避同类问题；Doctor 侧未动。
7. **`doctor_info` 有两套科室表达**：`department`（varchar 文本）与 `department_id`（外键，2026-11-10 起已回填）。关联查询只认 `department_id`，新增医生时若只填文本列会导致关联查询查不到该医生。
8. **JSON 中文双重编码**：`/queryAllDoctors` 等接口返回中文呈 mojibake（`application.properties` 的数据源参数含 `characterEncoding=utf-8`，但响应体未按 UTF-8 输出）。Department 新接口同样存在，属历史问题，未在本轮修。

## 5. 历史：2026-11-03 覆盖事件及之后

> 以下为历史记录。**注意**：第 7 节「本轮未提交的 git 改动一览」所述改动后续已被提交并推送（`13f5bc6` → e9fa66d → 08c418c → 387288c → cf24f32），不再是未提交状态。

2026-11-03 上午按 `jsj2434.rar`（课程原始压缩包）覆盖了 `jsj2434/`，把上个版本（18 测试、全局异常、全量建表）回退成课程原始实现，覆盖前完整快照在 [`bak/jsj2434-20261103-100731/`](bak/jsj2434-20261103-100731/MANIFEST.md)。

覆盖后陆续做了三次推进：

| 提交 | 内容 |
| --- | --- |
| `13f5bc6` | 覆盖回退本身 |
| `e9fa66d` | 页面改 Material Design，vendor 资产全离线 |
| `08c418c` | Doctor 增加单条件查询（`<choose>`）、动态更新（`<set>`）、批量查询（`<foreach>`） |
| `387288c` | 入库 Material Design 风格包与回滚快照 |
| `cf24f32` | 同步 jsj2434 README |

当前 jsj2434 的实际能力（已按代码核实）：

- **User**：`/` `/toLogin` `/login` `/toMain` `/logout` `/logout2` `/test/{name}/{password}` `/selectAllUsers` `/queryUserById/{id}` `/queryUserByNameAndPassword/{u}/{p}`；登录成功 `forward:/selectAllUsers`。
- **Doctor**：`/queryAllDoctors` `/doctorList` `/queryDoctorById` `/addDoctor` `/doctorQuery` `/queryDoctorsByCondition` `/queryDoctorsBySingleCondition` `/updateDoctor` `/queryDoctorsByIds`。
- **异常处理**：`GlobalExceptionHandler`/`Result` 已删，异常走 Spring Boot 默认处理。
- **测试**：仅 `Jsj2434ApplicationTests.contextLoads`。

## 6. 关键路径速查

| 项 | 值 |
| --- | --- |
| 仓库 / 远端 | `D:\project\githubclone\web` / `github.com/dessert28/web`（origin 为 SSH `git@github.com:dessert28/web.git`），主分支 `main` |
| 主项目 | `jsj2434/`（`com.zjsru`，端口 8080，账号 `admin/123`） |
| JDK 21 | **ASUS 本机 `D:\pc\.jdks\graalvm-jdk-21.0.7`**（`D:\project\.jdks\` 在本机不存在，2026-12-02 复核） |
| JDK 17 | `D:\pc\.jdks\graalvm-jdk-17.0.12`（仅归档的 shiyan2 用） |
| Maven | 无全局 `mvn`，统一 `.\mvnw.cmd` |
| MySQL | `localhost:3306`，`root/root`，库 **`mybatis`**，用根 `mybatis.sql` 手工导入 |
| 只读备份区 | `bak/`（只允许读取和新建，不允许修改） |
