# web — Java Web 课程练习仓库

主项目是 **[`jsj2434/`](jsj2434/)**，当前分支 **`main`**（2026-12-15）：User 登录/列表 + Doctor 查询/新增 + Department 科室关联 + **智能预问诊**（Spring AI + OpenAI 兼容网关）+ **Spring Boot 邮件发送实验**（Spring Mail，指导书 2.1~3.2 + 定时发送扩展）。
其余工程是早期练习，已整体移入 **[`archive/`](archive/)**，只作留档，不再维护。

## 主项目：jsj2434

Spring Boot **3.5.9** · Java 21 · Thymeleaf · MyBatis · MySQL 8 · **Spring Security 6** · **Spring AI 1.1.2** · **Spring Mail**，包名 `com.zjsru`，默认端口 **8083**。

| 模块 | 内容 |
| --- | --- |
| User | Spring Security 认证（数据库 `sys_user` 三表 RBAC），账号 `admin` / `doctor` / `patient`，密码 `1234`（BCrypt）；按角色落点 |
| Doctor | 列表、按 id 查询、新增、条件查询（`<where>`）、单条件（`<choose>`）、动态更新（`<set>`）、批量查询（`<foreach>`） |
| Department | 科室与医生一对多关联查询（MyBatis `<resultMap>` + `<collection>`），每个科室一张卡片 |
| 智能问诊 | Spring AI（OpenAI 兼容协议），前端回传历史、后端截断至 12 条、system + messages 拼装、多轮上下文 |
| 邮件发送 | `spring-boot-starter-mail` + `SendEmailService`（`SimpleMailMessage` 纯文本）；配置走 `MAIL_USERNAME` / `MAIL_AUTH_CODE` 环境变量，不入库。定时发送由 `ScheduledMailService` 承担，默认关闭，`MAIL_SCHEDULE_ENABLED=true` 开启 |
| 界面 | Material Design，**全离线**（Tailwind 运行时 + 内嵌 Roboto，约 950 KB，不依赖 CDN）|

```powershell
cd jsj2434
$env:JAVA_HOME = 'D:\pc\.jdks\graalvm-jdk-21.0.7'   # 本机：D:\project\.jdks\graalvm-jdk-21.0.7；主开发机见 AGENTS.md
$env:AI_API_KEY = 'sk-你的网关Key'                  # 真实调用问诊接口前设置；无 Key 也能启动和跑测试
.\mvnw.cmd spring-boot:run --args='--server.port=8083'   # http://localhost:8083/
.\mvnw.cmd -B clean compile                              # 编译验证
.\mvnw.cmd -B clean test                                 # 40 个测试（需 MySQL，见下方邮件测试说明）
```

**邮件测试注意**（`com.zjsru.mail.SendMailTest`）：这是指导书 3.2 的**真实发信测试**，`@Test` 无条件执行，每次跑 `mvn test` 都会真发一封邮件。它有两类前置条件：
- 环境变量 `MAIL_USERNAME`（发件 QQ 邮箱）与 `MAIL_AUTH_CODE`（该邮箱的 SMTP 授权码）必须设置，否则认证失败；
- 测试类里 `String to = "你的收件邮箱@qq.com";` 是占位符，必须改成你自己的真实邮箱。

未配置这两项时，**全量测试会因发信测试失败**；只想验证其它 39 个测试可先跑 `.\mvnw.cmd -B -o clean test-compile`（只编译不执行），或临时排除该类。授权码绝不可写进配置文件或提交到 Git。

**定时发送**：`ScheduledMailService` 默认关闭，避免启动/测试误发。启用示例：

```powershell
$env:MAIL_USERNAME = '你的发件QQ邮箱'
$env:MAIL_AUTH_CODE = '该邮箱的SMTP授权码'
$env:MAIL_SCHEDULE_ENABLED = 'true'
$env:MAIL_SCHEDULE_TO = '收件邮箱@qq.com'
$env:MAIL_SCHEDULE_CRON = '0 0 9 * * *'   # 每天 09:00，Spring 6 段 cron
.\mvnw.cmd spring-boot:run
```

`MAIL_SCHEDULE_SUBJECT` / `MAIL_SCHEDULE_TEXT` 可覆盖默认主题与正文；`MAIL_SCHEDULE_ZONE` 默认 `Asia/Shanghai`。发件人或收件人缺失时任务只记日志并跳过。

**数据库前置条件（不满足则启动即失败）**：MySQL 8 于 `localhost:3306`，账号 `root/root`，库名 **`mybatis`**，需要 6 张表：`tb_users`、`doctor_info`、`doctor_department`、`sys_user`、`sys_role`、`sys_user_role`（RBAC）。建表脚本是仓库根的 [`mybatis.sql`](mybatis.sql)（Navicat 导出，含数十张表），**需手动导入一次**：

```
mysql -uroot -p < mybatis.sql
```

> jsj2434 **没有**自动建表配置（`application.properties` 无 `spring.sql.init.*`），换机器一定要先建库。
> 
> **注意**：`main` 的 Boot 版本由 4.0.8 降至 3.5.9（以兼容 Spring AI 1.1.2），历史沿革见 [HANDOFF.md](HANDOFF.md)。

路由表、代码结构、前端资产说明见 **[jsj2434/README.md](jsj2434/README.md)**。

## 分支状态

| 分支 | 状态 | 特点 |
| --- | --- | --- |
| `main` | **当前分支，已推送** `adebf75` | Boot 3.5.9 + Security 6 + Spring AI 1.1.2 + Spring Mail，智能问诊与邮件实验，端口 8083，36 测试 |
| `feat/ai-consult` | 留档，与远端一致 | 停在 `82597a1`，不含 `sy3/` / `zhizhentong/` / 邮件实验 |

`main` 已包含 `feat/ai-consult` 的全部能力并更进一步；当前所有工作都在 `main`。

## 分支与切换

智能问诊与邮件实验现在都在 `main` 上（`feat/ai-consult` 是历史功能分支，仅留档）。当前无需切换分支：

```powershell
git checkout main      # 当前分支，含 AI 问诊 + 邮件实验，Boot 3.5.9，36 测试，端口 8083
git checkout feat/ai-consult   # 历史分支，不含 sy3/zhizhentong/邮件实验，仅追溯用
```

后续新功能直接在 `main` 开发；推送前仍按约定先 `git status` 确认、与用户确认。

## 归档工程（`archive/`）

以下工程保留完整历史（`git mv` 迁移，可用 `git log --follow` 追溯），仅作留档：

| 目录 | 内容 | 技术栈 | 状态 |
| --- | --- | --- | --- |
| [`archive/demo/`](archive/demo/) | 课堂参考实现，jsj2434 照它复刻 | Spring Boot 3.5.9 · Java 21 · Spring Security 6 | 只读留档 |
| [`archive/shiyan2/`](archive/shiyan2/) | 实验二：商品信息管理（静态 List） | Spring Boot 4.1.1 · Java 17 | 只读留档 |
| [`archive/Test34/`](archive/Test34/) | Maven 空壳，仅 Hello World | Java 21 | 只读留档 |
| [`archive/sy1/`](archive/sy1/) | ASP.NET Web 应用空模板 | .NET Framework 4.7.2 | 未开发，本仓库无法构建 |
| [`archive/material-design-style-pack/`](archive/material-design-style-pack/) | jsj2434 界面风格包（含同名 `.zip`） | CSS / Tailwind 令牌 | 参考资产 |
| [`archive/login-demo/`](archive/login-demo/) | 整理时发现的空目录骨架（0 个文件），来源不明，只留档说明 | — | 空壳留档 |

归档工程各自的 README 在各自目录下；它们的构建命令已不纳入日常验证。

## 其他项目

| 目录 | 内容 | 技术栈 | 状态 |
| --- | --- | --- | --- |
| [`sy3/`](sy3/) | 综合实验：智能预问诊与门诊预约挂号系统（端口 8084） | Spring Boot 3.5.9 · Spring Security 6 · Spring AI 1.1.2 · MyBatis · Vue 3 | 已并入 `main` |
| [`zhizhentong/`](zhizhentong/) | Web 课程大作业：智诊通患者端智能导诊系统（从 `zhidao` 仓库 `homework/spring-ai-adapter@5a1e0b4` 干净快照迁入） | Spring Boot · Spring AI · Vue 3 | 已并入 `main` |
| `hospital-registration/` | 2026-11-13 新增的实验二独立子项目（医院挂号系统）| Spring Boot 3.5.9 · MyBatis · MySQL 8 · Java 21 | **独立仓库**，39 测试已推送 |
| `chapter09/` | 邮件发送实验指导书原版（Boot 2.7 + `javax.mail`），只做到 2.3 | Spring Boot 2.7.18 · Java 17 | 本地子项目，未入库 |

`hospital-registration/` 是独立的 Git 子仓库（有自己的 `.git` 和远端），工作流与本仓库隔离。
`chapter09/` 是按指导书原样搭建的对照工程（`com.itheima`），实际维护的是 `jsj2434` 里的 Boot 3 适配版；它目前是本地未跟踪目录，未推送。

## 仓库其他内容

| 路径 | 说明 |
| --- | --- |
| [`mybatis.sql`](mybatis.sql) | MySQL 库 `mybatis` 的全量建表 + 演示数据脚本，**主项目要用** |
| [`SpringBoot邮件发送实验指导书.pdf`](SpringBoot邮件发送实验指导书.pdf) | 邮件实验指导书，jsj2434 邮件功能按它实现（2.1~3.2 已完成） |
| [`email/`](email/) | 邮件实验素材：`newyear.png`（内嵌图）、`元旦放假事宜.txt`（附件），供环节三使用 |
| [`bak/`](bak/) | 只读快照区：2026-11-03 覆盖前的整树、Material Design 改造前的回滚材料。内有说明「只允许读取和新建，不允许修改」 |
| `demo.zip` / `jsj2434.rar` | 早期压缩快照，内容与目录源码**不一致**，勿当源码用（AGENTS.md 硬红线：不可删改） |
| `LICENSE` | GPL-3.0 |

## 环境要求

| 组件 | main 分支 | feat/ai-consult 分支 |
| --- | --- | --- |
| Boot 版本 | 3.5.9 | 3.5.9 ✓ |
| JDK | 21（`graalvm-jdk-21.0.7`） | 21（`graalvm-jdk-21.0.7`） |
| Spring Security | 6（`config/WebAuthConfig.java`，认证来自 `sys_user` 三表） | 6 ✓，同上 |
| MyBatis | 3.0.5 | 3.0.5 ✓ |
| Spring AI | ❌ 无 | 1.1.2（OpenAI 兼容协议） |
| 测试数 | 23（原有 Business 测试 + 7 个 Department） | 36（+12 个 AI 测试 + 1 个邮件发信测试，后者需配置邮箱） |
| 端口 | 8080 | 8083（防端口占用） |
| MySQL 表数 | 6 | 6（同上） |

> 路径因机器而异：本机 JDK 21 在 `D:\project\.jdks\graalvm-jdk-21.0.7`，主开发机在 `D:\pc\.jdks\graalvm-jdk-21.0.7`（见 [AGENTS.md](AGENTS.md) 第 2 节）。首次构建需要联网下载依赖。

## 文档与约定

- **[AGENTS.md](AGENTS.md)** — 在本仓库工作的规则与红线，改代码前**必读**。尤其注意：
  - 硬红线：不删除 `LICENSE`、`demo.zip`、`jsj2434.rar`；不删/改 `.gitignore`；不提交 `target/`、IDE 状态、`data/`、`uploads/`
  - Git：推送前必须 `git status` 确认，仅推送业务改动；不要 `git push --force` 或改写历史
  - 分支：主项目在 `main`；新功能在 `feat/*` 分支，本地开发完成后与用户确认再推送
  
- **[HANDOFF.md](HANDOFF.md)** — 交接状态、改动历史、已知问题与回滚步骤。每次接手新任务前读一遍。

- **提交信息**：沿用 `feat(scope): ...`、`fix: ...`、`docs: ...`、`chore: ...` 的形式。涉及具体项目时带作用域（如 `feat(jsj2434): ...`）；正文写清「为什么改、改了哪几处、怎么验证的」。

- **远端**：`github.com/dessert28/web`（`https://github.com/dessert28/web.git` 或 SSH `git@github.com:dessert28/web.git`），分支 `main`。**推送前先与用户确认**（除非用户明确要求推送）。

- **验证**：改任何代码后必须跑对应项目的全量测试，把结果写进交付说明。见各项目 README 的「运行」或「测试」节。
