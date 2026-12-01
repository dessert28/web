# jsj2434 — 课程实验复刻 + 智能预问诊（User 登录 + Doctor 查询/新增 + Department 科室关联 + AI 问诊）

在 [`archive/demo/`](../archive/demo/) 登录示例的基础上扩展为多个模块。2026-11-03 按 [`jsj2434.rar`](../jsj2434.rar) 覆盖回退为课程原始实现，之后陆续补全 Spring Security、Department 关联查询、智能问诊三块功能。当前分支 **`feat/ai-consult`**（2026-12-01，本地提交完成，未推送）。

包名 `com.zjsru`，默认端口 **8083**（`main` 分支为 8080；改为 8083 防止与其他进程冲突）。

- 技术栈：Spring Boot **3.5.9** · Java 21 · Thymeleaf · MyBatis · MySQL 8 · **Spring Security 6** · Spring AI 1.1.2（OpenAI 兼容协议）
- 版本说明：为接入 Spring AI 1.1.2，父版本从 4.0.8 降到 3.5.9；webmvc 专用 starter/测试包换回 Boot 3 名字，MyBatis starter 4.0.1 → 3.0.5。回退见 [HANDOFF.md](../HANDOFF.md) 顶部「0-新6」节。
- 模型网关：`https://www.anzhiyu.com/v1`（OpenAI 兼容），当前账号仅允许模型 `deepseek-v4.1-flash-1017`；`qwen-plus` 会返回 `API_KEY_MODEL_NOT_ALLOWED`。
- 演示账号：数据库 `sys_user` 三表里的 `admin` / `doctor` / `patient`，密码统一 `1234`（BCrypt），角色决定登录后的落点
- 界面：Material Design（风格来源 [`archive/material-design-style-pack/`](../archive/material-design-style-pack/)），**全离线**，不依赖任何 CDN

## 运行

```powershell
$env:JAVA_HOME = 'D:\pc\.jdks\graalvm-jdk-21.0.7'   # 本机：D:\project\.jdks\graalvm-jdk-21.0.7
$env:AI_API_KEY = 'sk-你的网关Key'                  # 真实调用问诊接口前设置；无 Key 也能启动和跑测试
.\mvnw.cmd spring-boot:run --args='--server.port=8083'   # http://localhost:8083/
.\mvnw.cmd -B clean compile                               # 编译验证
.\mvnw.cmd -B clean test                                  # 35 个测试（需 MySQL）
```

> 不设 `AI_API_KEY` 也能编译、启动和跑测试：`application.properties` 里的占位值只用于让上下文启动；真正调用会返回 `Result{code:500,msg:"AI 服务调用失败：HTTP 401 ..."}`，不会是 `undefined`。设置环境变量后需重启应用。模型名可用 `AI_MODEL` 覆盖，默认 `deepseek-v4.1-flash-1017`。
> 
> **端口改为 8083** 是为了防止与其他 Java 进程冲突；若要改回 8080 或其他端口，直接用 `--args='--server.port=XXXX'` 覆盖。

前置条件：本机 MySQL 8 已启动，`localhost:3306`，账号 `root/root`，库 `mybatis` 已建好 **6 张表**：

| 表名 | 用途 |
| --- | --- |
| `tb_users` | User 模块演示（遗留表，当前认证不用） |
| `doctor_info` | Doctor 模块数据 |
| `doctor_department` | 科室表，Department 模块用 |
| `sys_user` | RBAC 用户表（Spring Security 认证来源） |
| `sys_role` | RBAC 角色表 |
| `sys_user_role` | RBAC 用户-角色中间表 |

全量建表 + 演示数据脚本在仓库根 [`mybatis.sql`](../mybatis.sql)（Navicat 导出，含数十张表），手动导入一次即可：

```
mysql -uroot -p < ..\mybatis.sql
```

> 当前 jsj2434 **没有**自动建表配置（`application.properties` 无 `spring.sql.init.*`），换机器请先建库。

## 路由

| 方法 | 路径 | 行为 |
| --- | --- | --- |
| GET | `/` | 欢迎页 `index.html` |
| GET | `/login` | 登录表单 `login.html`（公开）；旧地址 `/toLogin` 保留兼容 |
| POST | `/login` | Spring Security `formLogin` 处理，按角色跳 `/selectAllUsers`、`/doctorList`、`/departmentList`，失败 `/login?error` |
| GET/POST | `/toMain` | 主页，模型带 `username` |
| GET/POST | `/logout` | Spring Security `logoutUrl` 前置拦截：销毁会话并重定向 `/login?logout`；**旧的「返回张三 JSON」行为已被覆盖，controller 同名方法不再生效** |
| GET | `/test/{name}/{password}` | Restful 路径参数绑定演示，渲染 `main` |
| GET | `/selectAllUsers` | 查询 `tb_users` 全部用户，渲染 `main` 表格 |
| GET | `/queryUserById/{id}` | 按主键查询用户，返回 JSON |
| GET | `/queryUserByNameAndPassword/{username}/{password}` | 按用户名 + 明文密码查询，返回 JSON |
| GET | `/queryAllDoctors` | 查询 `doctor_info` 全部医生，返回 JSON |
| GET | `/doctorList` | 渲染 `doctorList.html` 医生表格 |
| GET | `/queryDoctorById?id=` | 按 id 查询医生，返回 JSON |
| POST | `/addDoctor` | 以表单参数新增医生，返回受影响行数 |
| GET | `/doctorQuery` | 条件查询，渲染 `doctorQuery.html`（条件回显 + 空结果提示） |
| GET | `/queryDoctorsByCondition` | 条件查询（JSON），按姓名 / 科室 / 职称 `like` 模糊 |
| GET | `/queryDoctorsBySingleCondition` | 单条件查询（JSON），`<choose>` 只取第一个成立的条件，都不填默认主任医师 |
| POST | `/updateDoctor` | 动态更新（JSON），只更新传入字段；id 为空或无可用字段时返回 0 |
| GET | `/queryDepartmentInfoAndDoctorsByDeptId?deptId=` | 科室 + 医生一对多关联查询（JSON）；`deptId` 缺失或不存在时返回空正文（200） |
| GET | `/departmentList` | 渲染 `departmentList.html`，每个科室一张卡片 + 该科室医生表格 |
| GET | `/ai-consult` | 智能预问诊页（Thymeleaf + Vue 3 CDN，匿名可访问）；若无联网则 Vue 加载失败但页面不白屏 |
| POST | `/api/public/ai/consult` | 问诊接口，请求体 `{symptom, history?}`，返回 `Result<String>` |
| GET | `/api/public/ai/consult?symptom=` | 课堂演示入口，固定单轮（不带历史） |

## 代码结构

| 类/文件 | 作用 |
| --- | --- |
| `controller/UserController.java` | User 路由：登录页 / 用户列表 / 按 id 或用户名+密码查询；登录与注销由 Spring Security 接管 |
| `controller/DoctorController.java` | Doctor 路由：列表 / 按 id 查询 / 新增 / 条件查询 / 单条件查询 / 动态更新 |
| `controller/DepartmentController.java` | Department 路由：科室关联查询 / 科室列表页 |
| `controller/AiConsultController.java` | AI 问诊：页面与 POST/GET 接口；局部 `@ExceptionHandler` 统一返回 `Result` |
| `mapper/UserMapper.java` + `.xml` | 注解 SQL 操作 `tb_users`；XML 的 `findByUsername` / `findRolesByUserId` 查 `sys_*` 三表（Spring Security 认证来源） |
| `mapper/DoctorMapper.java` + `.xml` | MyBatis XML 映射：`<where>` 条件、`<choose>` 单条件、`<set>` 动态更新、`<foreach>` 批量查询 |
| `mapper/DepartmentMapper.java` + `.xml` | MyBatis XML 映射：`doctor_department` **LEFT JOIN** `doctor_info`，用 `<resultMap>` + `<collection>` 做一对多聚合 |
| `service/UserService` / `UserServiceImpl` | User 业务层（当前认证已用数据库，该层成为遗留代码） |
| `service/DoctorService` / `DoctorServiceImpl` | Doctor 业务层；参数守卫 |
| `service/DepartmentService` / `DepartmentServiceImpl` | Department 业务层；参数守卫 |
| `service/DataBaseUserDeatilsService` | Spring Security `UserDetailsService` 实现，从 `sys_user` 三表查认证数据 |
| `service/AiConsultService` | AI 问诊逻辑：system 提示词 + messages 拼装、历史截断至 12 条、单轮/多轮入口 |
| `service/ChatTurn` | 一轮历史记录 `{role, content, ok}` |
| `domain/Result.java` | 统一 JSON 响应结构 `{code, msg, data}` |
| `domain/Users.java` / `Doctor.java` / `Department.java` | 数据模型，Lombok `@Data` |
| `config/WebAuthConfig.java` | Spring Security 6：认证来自数据库、CSRF 关闭、`/`、`/login`、`/toLogin`、`/ai-consult`、`/api/public/**` 公开 |
| `templates/` | 页面模板：`index` / `login` / `main` / `doctorList` / `doctorQuery` / `departmentList` / `ai-consult` |
| `static/vendor/` / `static/css/` | Material Design 离线资产（Tailwind、Roboto、主题扩展） |

## 前端资产（Material Design，全离线）

| 路径 | 作用 |
| --- | --- |
| `static/vendor/tailwindcss-3.4.16.js` | Tailwind Play 运行时本地副本（451 KB） |
| `static/vendor/md-material.config.js` | 主题扩展层：Material 色板、dp1–dp8 双层阴影、`cubic-bezier(0.4,0,0.2,1)` 缓动 |
| `static/vendor/md-roboto.css` | Roboto 400/500/700，base64 内嵌（496 KB），中文回退到 Microsoft YaHei |
| `static/css/md-material.css` | 组件层：涟漪、浮动标签、表格、app bar、焦点环、reduced-motion 降级 |

> 四个文件合计约 950 KB，换来断网可用。生产环境应改用 PostCSS 构建而非 Play CDN 运行时。

## 说明

### 技术栈与版本

- **Spring Boot**：当前 **3.5.9**（从 4.0.8 降级以兼容 Spring AI 1.1.2）；`main` 分支为 4.0.8，回退见 [HANDOFF.md](../HANDOFF.md) 顶部
- **Spring Security 6**（随 Boot 3.5.9）：认证来自 `DataBaseUserDeatilsService` → `UserMapper` 查 `sys_user` / `sys_user_role` / `sys_role`，密码由 BCrypt 校验
- **MyBatis 3.0.5**（从 4.0.1 降级，兼容 Boot 3.5.9）：操作 `tb_users`、`doctor_info`、`doctor_department`
- **Spring AI 1.1.2**：OpenAI 兼容协议，本地测试用桩 `ChatModel`，真实环境需 `AI_API_KEY` 环境变量

### 认证与授权

- **登录账号**：`sys_user` 表里的 `admin` / `doctor` / `patient`，密码统一 `1234`（BCrypt）
- **角色控制**：
  - `ADMIN`：可进用户管理（`/selectAllUsers`），可增改医生
  - `ADMIN` / `DOCTOR`：可增改医生
  - 三种角色都能浏览科室与医生列表
- **路由公开**：`/`、`/login`、`/toLogin`、`/ai-consult`、`/api/public/**`、静态资源；其余需登录
- **CSRF**：当前关闭（登录表单无 token）；若启用 CSRF 需给 `login.html` 表单加 token
- **注意**：`/api/public/**` 匿名可调，会消耗模型网关额度；仅适合课程演示，生产环境需加认证/限流或恢复 token 校验

### 智能问诊

- **模型无状态**：后端不保存对话上下文，完全靠前端回传 `history`（`[{role, content}]` 数组）
- **后端处理**：
  - 单轮：只用本次症状 + 系统提示词
  - 多轮：system 提示词 + 历史消息 + 本次输入，最多保留最近 12 条历史
  - 失败轮次（`ok:false`）不进历史
- **前端保存**：同时维护展示用 HTML 和回传用原文，区分成功/失败
- **联网依赖**：Vue 3 从 CDN 加载；无联网时 Vue 加载失败但页面不白屏，可手工调试
- **模型网关**：`https://www.anzhiyu.com/v1`（OpenAI 兼容），当前账号仅允许 `deepseek-v4.1-flash-1017`

### 页面导航与品牌

- **统一导航**：所有登录页共用 `fragments/appbar.html`（title、app bar、角色菜单）
- **品牌文案**：「医院信息管理系统」统一站点文案
- **角色可见**：用 Thymeleaf `th:if` 按 `navRole` 显示/隐藏菜单项（项目未引 `thymeleaf-extras-springsecurity6`）

### 代码梳理

- **手工登录已清除**：`UserService.login` / `UserServiceImpl.login` 的 `admin/123` 判断、`/logout2` 提示页都不存在
- **登录路径唯一**：只有 Spring Security 一条，`UserController` 的同名方法已删；旧接口如 `queryUserByNameAndPassword` 仍存在作为演示
- **异常处理**：普通路由走 Spring Boot 默认处理（无全局 `GlobalExceptionHandler`）；AI 问诊控制器自带局部 `@ExceptionHandler`，统一返回 `Result`
- **MyBatis 参数**：`DoctorMapper.xml#queryDoctorById` 用单参数 `#{doctorid}` 对应方法参数名；多参数需 `@Param`

### 数据一致性

- **科室表达**：`doctor_info` 同时存在 `department`（历史文本列）与 `department_id`（外键），关联查询只认后者
- **新增医生**：若只填 `department` 文本不填 `department_id`，关联查询查不到该医生；两者应保持一致

### 测试（35 个）

| 类 | 数 | 覆盖范围 |
| --- | --- | --- |
| `Jsj2434ApplicationTests` | 1 | 上下文启动 |
| `DepartmentModuleTests` | 7 | Department 一对多聚合、空科室处理 |
| `SecurityConfigTests` | 15 | 公开页、未登录重定向、登录成功/失败、会话持久化、注销失效 |
| `AiConsultServiceTests` | 5 | 单轮与多轮问诊、历史截断、脏历史过滤 |
| `AiConsultControllerTests` | 5 | POST/GET 接口、空症状校验、异常兜底 |
| `AiConsultSecurityTests` | 2 | 问诊页与接口匿名可达 |

> 所有 AI 测试都用桩 `ChatModel`（不联网、不消耗额度）；Security 和 Department 测试走真实过滤器链与数据库。

### 前置条件与升级路径

- **MySQL 表数变化**：`main` 分支（23 测试）需 6 张表；`feat/ai-consult` 分支（35 测试）仍需同样 6 张
- **版本切换**：
  ```powershell
  # 切到 main（Boot 4.0.8，23 测试，8080）
  git checkout main
  
  # 回到 feat/ai-consult（Boot 3.5.9，35 测试，8083）
  git checkout feat/ai-consult
  ```
- **旧库升级**：`mybatis.sql` 已补 6 条科室数据和 `department_id` 回填；用旧库仅需手工执行 `ALTER TABLE ... ADD COLUMN dept_phone` 和回填 `UPDATE`，不用重导
