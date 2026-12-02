# sy3 — 智能预问诊与门诊预约挂号系统

基于 [`jsj2434/`](../jsj2434/) 演进的独立子项目，实现《智能预问诊与门诊预约挂号》综合实验全部要求：多轮智能预问诊 + 科室浏览检索 + 医生排班详情 + 并发防超卖挂号/取消 + 医生工作台数据隔离 + Spring Security 6 RBAC 与 CSRF 防护。

详细架构与数据库设计见 [`DESIGN.md`](DESIGN.md)。

## 1. 运行环境与数据库准备

- **JDK**：21（本机实测 `D:\pc\.jdks\graalvm-jdk-21.0.7`）
- **端口**：`8084`
- **数据库**：MySQL 8，`localhost:3306`，库名 `mybatis`（需已导入仓库根 [`mybatis.sql`](../mybatis.sql)）

执行增量初始化脚本（幂等，只补列与新增 `sy3_schedule` / `sy3_appointment`，不影响 `jsj2434` 与 `hospital-registration`）：

```powershell
Get-Content -Raw -Encoding UTF8 D:\project\githubclone\web\sy3\db\sy3-init.sql | & 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe' --default-character-set=utf8mb4 -uroot -proot mybatis
```

## 2. 启动与测试

```powershell
cd D:\project\githubclone\web\sy3
$env:JAVA_HOME = 'D:\pc\.jdks\graalvm-jdk-21.0.7'
$env:AI_API_KEY = 'sk-你的网关Key'   # 仅调用真实 AI 问诊时需要；测试均用桩 ChatModel
.\mvnw.cmd -B clean test
.\mvnw.cmd spring-boot:run           # http://localhost:8084/
```

## 3. 演示账号（密码统一为 `1234`）

| 角色 | 账号 | 说明 |
| --- | --- | --- |
| 患者 | `patient` / `patient2` | 可预约、查看我的预约、取消预约 |
| 医生 | `doctor`（张伟·心内科）/ `doctor2`（李娜·儿科） | 仅查看本人名下预约 |
| 管理员 | `admin` | 科室/医生浏览、工作台视图 |

## 4. 核心路由

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/`、`/index` | 公开 | 科室首页与关键词模糊检索 |
| GET/POST | `/login`、`/logout` | 公开/已登录 | Spring Security 登录与注销（带 CSRF，支持登录后回跳） |
| GET/POST | `/ai-consult`、`/api/public/ai/consult` | 需登录（`app.ai.demo-mode=true` 时放行） | 多轮智能预问诊（最多保留最近 12 条历史） |
| GET/POST | `/ai-settings`、`/api/llm-config/**` | 需登录（`app.ai.demo-mode=true` 时放行） | 前端设置网关 URL / 模型名 / API Key（支持预设、拉取模型、测试连接与 localStorage 静默同步） |
| GET | `/department/{id}` | 已登录 | 科室医生列表（支持按职称/剩余号源排序） |
| GET | `/doctor/{id}` | 已登录 | 医生详情与未来出诊排班 |
| GET/POST | `/appointment/create`、`/api/appointment/create` | 仅 `PATIENT` | 预约提交（事务扣减号源 + 唯一索引防重） |
| GET/POST | `/appointment/my`、`/api/appointment/cancel` | 仅 `PATIENT` | 我的预约列表与状态机取消回补号源 |
| GET | `/doctor/workbench`、`/api/doctor/appointments` | `DOCTOR`/`ADMIN` | 医生接诊工作台（按登录身份隔离） |
