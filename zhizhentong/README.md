# 智诊通 · 患者端智能导诊与健康管理系统

> 把一次就诊拆成「去之前 — 在院内 — 回家后」三段，围绕患者跨院档案、导诊分诊、预约与诊后随访形成闭环。
>
> 2026 课程大作业交付版 · **Spring Boot 3 单体全栈 + React 18**（原 Node BFF 已下线）

[![backend tests](https://img.shields.io/badge/backend%20tests-410%20passed-brightgreen)]()
[![frontend tests](https://img.shields.io/badge/frontend%20tests-549%20passed-brightgreen)]()
[![tsc](https://img.shields.io/badge/tsc-strict-blue)]()
[![eslint](https://img.shields.io/badge/eslint-0%20errors%20%2F%200%20warnings-brightgreen)]()
[![tables](https://img.shields.io/badge/MySQL%20tables-37-informational)]()
[![docs](https://img.shields.io/badge/verification-docs%2F20-0f766e)](docs/20-功能回补与验证记录.md)

## 快速开始

### 环境要求

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| Node.js | ≥ 22.22.2 | `.nvmrc` 已锁定 `22.22.2` |
| pnpm | 9.15.0 | 见 `frontend/package.json` 的 `packageManager` |
| JDK | 17 | 本机可用 `D:\pc\.jdks\graalvm-jdk-17.0.12` |
| Maven | 3.9+ | 可用项目环境中的 `mvn` / `mvn.cmd` |
| MySQL | 8.x（可选） | 默认 H2 内存库；`--spring.profiles.active=mysql` 时使用 |

### 启动方式

Windows 双击：

- `启动智诊通.bat`：开发模式，分别启动后端 `:8080` 与前端 `:5173`。
- `启动智诊通-单进程.bat`：先 `pnpm build`，再由 Spring Boot 在 `:8080` 同源托管前端与 `/api`。

手动方式：

```bash
cd frontend && pnpm install && pnpm dev     # http://localhost:5173
cd backend && mvn spring-boot:run           # http://localhost:8080
```

演示账号（密码均为 `demo1234`）：

| 账号 | 角色 | 入口 |
| --- | --- | --- |
| `demo` | 患者 | `/` 患者端首页、`/chat`、`/health`、`/care`、`/family`、`/summary` |
| `doctor` | 医生 | `/doctor` 医生工作台、`/doctor/brief` |
| `admin` | 管理员 | `/admin` 管理后台、`/admin/his` |

### 已补齐的就诊与备份流程

| 功能 | 入口 |
| --- | --- |
| 预约改约 | 「我的」→ 预约记录 →「改约」。按日期查询可用时段，确认后重新分配号源 |
| 医生接诊 | `/doctor` 的「今日队列」支持完成就诊、添加接诊记录及调阅病历详情。演示医生账号对应解放路院区心血管内科 |
| 院区权限 | 平台管理员在「用户」里给管理员绑定院区。院区管理员可以访问授权院区的统计、地点、科室、医生、排班、公告和 HIS 运维 |
| 病历备份 | `/settings` 的「本地病历备份」可导出或导入 JSON。导入按记录 ID 去重，已有记录保留本地版本 |

默认使用 Mock 院方适配器。用 PowerShell 在 `backend/` 启动本地 HTTP 仿真时，保持默认端口 8080。

```powershell
$env:SPRING_PROFILES_ACTIVE = 'hospital-sim'
$env:ZHIDAO_HOSPITAL_MODE = 'http'
mvn spring-boot:run
```

HTTP 适配器通过 `ZHIDAO_HOSPITAL_BASE_URL`、`ZHIDAO_HOSPITAL_APP_KEY` 和 `ZHIDAO_HOSPITAL_APP_SECRET` 配置院方地址与凭据。院方可通过 `POST /api/his/queue-snapshot` 和 `POST /api/his/queue-call` 推送队列。预约排队卡展示院方实时数据、已过期数据或本地估算。

在已包含家庭档案和队列表的旧 MySQL 库上升级时，执行一次 [预约排班增量脚本](db/upgrade-booking-schedule.sql)。新建库的建表脚本已包含该列。

## 功能范围

- **患者端**：五 Agent 智能分诊与预约预览、跨院病历时间轴、重复检查提示、自测指标（血压/血糖/体重/体温）、用药计划与用药/过敏核对、医患随访与消息、家庭成员档案与 `X-Member-Id` 隔离、摘要分享/二维码/作废、本地备份导入导出、离线消息重发。
- **医生端**：30 天接诊窗口校验与审计、今日队列、完成就诊、接诊记录、患者历史与随访摘要、一次性分享令牌。
- **管理端**：院区数据权限、用户、医生档案与排班、院区与科室、公告、导诊知识库、HIS 凭据/推送/调阅审计。
- **AI 能力**：45 条合规知识库、BM25 + 向量 RRF 混合检索、同义扩展、二阶重排、三层接地检查、低分自检重试、会话记忆摘要、报告循证解读与复查提醒草稿。
- **安全边界**：7 类红线确定性短路（含自伤/严重过敏提示 120/12356）、11 条注入规则与上下文清洗、越界医疗诉求 pure/mixed 分流、病历出站前脱敏。
- **院区与 MCP**：Mock/HTTP 院区适配器、HIS 队列快照/叫号、仿真院区故障注入；MCP 2024-11-05 stdio 服务端/客户端与 4 个院方工具。

## 技术架构

```text
浏览器（React 18 + Vite 6 + TypeScript strict）
  ├ 端侧脱敏 / 语音输入 / TTS / IndexedDB / Service Worker
  │  只上送脱敏文本 + JWT
  ▼
Spring Boot 3（唯一后端，单体全栈）
  ├ /api/chat SSE：ChatOrchestrator → Supervisor / Triage / Retrieval / Scheduler / Reviewer
  ├ RAG：KnowledgeBase + EmbeddingService + Bm25Search + HybridSearch + RrfFusion
  ├ 安全：RedFlagRule / ChatRules / BoundaryRules / MedicationRules
  ├ 业务：患者 / 医生 / 管理端 / 随访 / HIS / 报告解读
  └ MCP：McpStdioServer / McpStdioClient / InProcHospitalToolClient
  ▼
MySQL 8（37 张表；默认 H2 内存库）
```

当前 AI 编排全部在 `backend/src/main/java/com/zhidao/agent/`，前端不再直接持有模型密钥；无 LLM Key 时自动降级到规则/抽取式链路。

## 数据库

共 **37 张业务表**（29 张基础/课程表 + 8 张回补表）：

`sys_admin_hospital`、`family_member`、`self_metric`、`medication_plan`、`follow_up_plan`、`follow_up_feedback`、`care_message`、`booking_queue_state`

- H2 测试：`schema.sql` + `schema-his.sql` + `schema-access.sql` + `schema-chat.sql` + `schema-visit.sql` + `schema-backport.sql`
- MySQL：`schema-mysql.sql` + `data-mysql.sql` + `data-demo-mysql.sql`；全量导出 `db/zhidao-mysql.sql` 同为 37 张表
- 已在本机 MySQL 8.0.46 以 `mysql` profile 启动验证：37 张表存在，演示账号登录成功

## AI 与安全

- **检索**：45 条知识库；未配置 `EMBEDDING_API_KEY` 时使用 FNV-1a 512 维哈希向量，配置后走 OpenAI 兼容 embeddings；BM25 + 向量经 RRF(k=60) 融合，再做同义扩展与确定性重排。
- **接地**：`RetrievalAgent` 检查极性反转、编造数值、bigram 重叠，不通过则回落抽取式；健康档案只作为事实上下文，不拼进检索 query。
- **红线**：`RedFlagRule` 7 类（胸痛、卒中、呼吸困难、意识改变、大出血、严重过敏、自伤），命中即短路，全程不经 LLM。
- **越界**：`BoundaryRules` 区分 `pure`（直接拒答）与 `mixed`（追加 caveat 后继续分诊）；注入检测支持中英文与子句剥离。
- **自检**：`ReviewerAgent` 低于阈值触发重试，连续 3 次低分熔断并保留固定免责声明。

## MCP 院方工具

- 默认 `zhidao.mcp.transport=inproc`，通过 `InProcHospitalToolClient` 直接调用 `HospitalAdapterRegistry` / `BookingService`。
- 需要真实 stdio 链路时显式配置子进程命令：

```powershell
$env:ZHIDAO_MCP_TRANSPORT = 'stdio'
$env:ZHIDAO_MCP_COMMAND = 'D:\pc\.jdks\graalvm-jdk-17.0.12\bin\java.exe'
$env:ZHIDAO_MCP_ARGS = '-cp "D:\project\githubclone\web\zhizhentong\backend\target\classes;<依赖 classpath>" com.zhidao.mcp.McpStdioMain'
```

- 后端 classpath 可用 `mvn dependency:build-classpath -Dmdep.outputFile=target/cp.txt` 生成；前端 `pnpm verify:mcp` 会读取 `backend/target/cp.txt` 并启动 `McpStdioMain` 验证协议握手与工具清单。
- 工具：`list_slots`、`hold_slot`、`list_hospitals`、`list_hospital_catalog`。stdio 启动/握手失败自动降级 inproc。

## 测试与验证

```powershell
# 后端全量（H2，JDK 17）
cd backend
$env:JAVA_HOME = 'D:\pc\.jdks\graalvm-jdk-17.0.12'
mvn -B -o test

# 前端
cd frontend
pnpm exec tsc -b --noEmit
pnpm exec eslint . --ext .ts,.tsx
pnpm exec vitest run
pnpm exec vite build

# MCP stdio 握手
pnpm verify:mcp
```

2026-12-28 实测：前端界面/页面/主题与 `zhidao` 最新 UI 同步（Web 范围，保留 Spring Boot 后端与 Java AI 编排）；后端 **410 tests, 0 failures**；前端 **44 files / 549 tests passed**，tsc/eslint 通过；浏览器实测首页、问诊、挂号、摘要（含一次性分享与医生查阅）、医生工作台、管理端概览/医生档案/排班/知识库均正常。详细历史记录见 [`docs/20-功能回补与验证记录.md`](docs/20-功能回补与验证记录.md)。

## 项目结构

```text
zhizhentong/
├── backend/                         Spring Boot 3 + MyBatis-Plus
│   ├── src/main/java/com/zhidao/
│   │   ├── agent/                   五 Agent、RAG、安全规则、报告解读
│   │   ├── adapter/                 Mock / HTTP 院区适配器与仿真院区
│   │   ├── mcp/                     MCP stdio 服务端/客户端/入口
│   │   ├── controller/ service/     患者、医生、管理端与 HIS 接口
│   │   ├── config/ security/        Security、JWT、乐观锁、MCP 选择
│   │   └── entity/ mapper/ dto/ vo/ 37 张表对应模型
│   └── src/main/resources/          application.yml、schema*.sql、data*.sql、kb-docs.json
├── frontend/                        React 18 + Vite 6 + TypeScript
│   ├── src/pages/                   患者端/医生端/管理端页面
│   ├── src/components/              事件渲染、摘要、隐私、离线横幅等
│   ├── src/lib/                     API、脱敏、备份、二维码、报告、健康工具
│   ├── src/hooks/                   SSE、在线状态、语音、TTS 等
│   ├── public/sw.js                 Service Worker
│   └── scripts/                     verify-all、verify-mcp、E2E 脚本
├── db/zhidao-mysql.sql              MySQL 全量导出（37 张表）
├── docs/                            设计文档、答辩指南、验证记录、证据页、截图
├── scripts/                         启停脚本
├── start.sh / 启动智诊通*.bat       本地启动入口
└── docker-compose.yml               MySQL 8 / pgvector 可选依赖
```

## 环境变量

- 前端模板：[`frontend/.env.example`](frontend/.env.example)（当前无需配置即可运行；模型密钥由后端持有）
- 后端模板：[`backend/env.example`](backend/env.example)
- 主要变量：`ZHIDAO_JWT_SECRET`、`ZHIDAO_LLM_API_KEY`、`ZHIDAO_LLM_MODEL`、`ZHIDAO_LLM_BASE_URL`、`EMBEDDING_API_KEY`、`ZHIDAO_HOSPITAL_MODE`、`ZHIDAO_MCP_TRANSPORT`、`ZHIDAO_MCP_COMMAND`、`ZHIDAO_MCP_ARGS`、`H2_URL`、`MYSQL_HOST/PORT/DB/USER/PASSWORD`。
- `ZHIDAO_JWT_SECRET` 在开发/测试 profile 有演示默认值；生产 profile（`mysql,prod`）为**必填、无默认值，缺失时启动失败**，部署前必须设置为随机值（见 [`backend/env.example`](backend/env.example) 与 [`docs/14-部署与运维.md`](docs/14-部署与运维.md)）。
- 仓库不包含真实密钥；`.env` 已被 `.gitignore` 排除。

## 已知边界

- 未接入真实医院 HIS，当前提供 Mock、HTTP 适配器与 `@Profile("hospital-sim")` 仿真端。
- 单实例部署：号源锁/限流为进程内实现，多实例需引入外部锁与限流。
- 视频模态未实现。
- 技术文档 docx/PDF 与答辩 PPT 尚未在本次回补后重新生成；工程结构与验证以仓库内文档为准。
- 部分管理端/家庭页组件以浏览器回归覆盖，尚未补独立组件测试文件。

## 文档导航

- [`docs/21-功能说明书.md`](docs/21-功能说明书.md)：当前交付版功能说明书（页面、功能、流程、权限与验证基线）
- [`docs/19-大作业项目说明书与答辩指南.md`](docs/19-大作业项目说明书与答辩指南.md)：完整项目说明、指标对照与答辩脚本
- [`docs/20-功能回补与验证记录.md`](docs/20-功能回补与验证记录.md)：本次回补清单、实跑命令与结果
- [`docs/evidence.html`](docs/evidence.html)：单文件证据页
- [`docs/18-AI迁移到后端.md`](docs/18-AI迁移到后端.md)：Node BFF → Spring Boot 迁移记录
- [`docs/README.md`](docs/README.md)：文档索引
