# jsj2434 — 课程实验复刻（User 登录/列表 + Doctor 查询/新增 + Department 科室关联）

在 [`archive/demo/`](../archive/demo/) 登录示例的基础上扩展为两个模块。2026-11-03 按 [`jsj2434.rar`](../jsj2434.rar) 覆盖回退为课程原始实现（当时的改动详见 [HANDOFF.md](../HANDOFF.md)）。

包名 `com.zjsru`，端口 8080。

- 技术栈：Spring Boot **3.5.9** · Java 21 · Thymeleaf · MyBatis · MySQL 8 · **Spring Security 6** · Spring AI 1.1.2（OpenAI 兼容协议）
- 版本说明：为接入 Spring AI 1.1.2，父版本从 4.0.8 降到 3.5.9；webmvc 专用 starter/测试包换回 Boot 3 名字，MyBatis starter 4.0.1 → 3.0.5。回退见 [HANDOFF.md](../HANDOFF.md) 顶部「0-新6」节。
- 模型网关：`https://www.anzhiyu.com/v1`（OpenAI 兼容），当前账号仅允许模型 `deepseek-v4.1-flash-1017`；`qwen-plus` 会返回 `API_KEY_MODEL_NOT_ALLOWED`。
- 演示账号：数据库 `sys_user` 三表里的 `admin` / `doctor` / `patient`，密码统一 `1234`（BCrypt），角色决定登录后的落点
- 界面：Material Design（风格来源 [`archive/material-design-style-pack/`](../archive/material-design-style-pack/)），**全离线**，不依赖任何 CDN

## 运行

```powershell
$env:JAVA_HOME = 'D:\pc\.jdks\graalvm-jdk-21.0.7'
$env:AI_API_KEY = 'sk-你的网关Key'           # 真实调用问诊接口前必须设置
.\mvnw.cmd spring-boot:run      # http://localhost:8080/
.\mvnw.cmd -B clean compile     # 编译验证
.\mvnw.cmd -B clean test        # 35 个测试（原 23 + 12 个问诊测试），需 MySQL
```

> 不设 `AI_API_KEY` 也能编译、启动和跑测试：`application.properties` 里的占位值只用于让上下文启动；真正调用会返回 `Result{code:500,msg:"AI 服务调用失败：HTTP 401 ..."}`，不会是 `undefined`。设置环境变量后需重启应用。模型名可用 `AI_MODEL` 覆盖，默认 `deepseek-v4.1-flash-1017`。

前置条件：本机 MySQL 8 已启动，`localhost:3306`，账号 `root/root`，库 `mybatis` 已建好 `tb_users`、`doctor_info`、`doctor_department` 与认证用的 `sys_user`、`sys_role`、`sys_user_role` 表。全量建表 + 演示数据脚本在仓库根 [`mybatis.sql`](../mybatis.sql)（Navicat 导出，含数十张表），手动导入一次即可：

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
| GET | `/ai-consult` | 智能预问诊页（Thymeleaf + Vue 3，匿名可访问） |
| POST | `/api/public/ai/consult` | 问诊接口，请求体 `{symptom, history?}`，返回 `Result<String>`；`history` 是 `[{role,content}]`，最多回传最近 12 条 |
| GET | `/api/public/ai/consult?symptom=` | 课堂演示入口，固定单轮（不带历史） |

## 代码结构

- `controller/UserController.java`：页面 / 登录页 / 用户查询路由；登录与注销由 Security 接管
- `controller/DoctorController.java`：医生查询 / 列表 / 新增 / 条件查询 / 单条件查询 / 动态更新路由
- `controller/DepartmentController.java`：科室关联查询 / 科室列表页路由
- `mapper/UserMapper.java` + `resources/mapper/UserMapper.xml`：注解 SQL 操作 `tb_users`，XML 的 `findByUsername` / `findRolesByUserId` 查 `sys_*` 三表做认证
- `mapper/DoctorMapper.java` + `resources/mapper/DoctorMapper.xml`：MyBatis XML 映射，操作 `doctor_info`（`<where>` 条件、`<choose>` 单条件、`<set>` 动态更新、`<foreach>` 批量查询）
- `mapper/DepartmentMapper.java` + `resources/mapper/DepartmentMapper.xml`：MyBatis XML 映射，`doctor_department` **LEFT JOIN** `doctor_info`，用 `<resultMap>` + `<collection>` 做一对多聚合
- `service/`：`UserService`/`UserServiceImpl`、`DoctorService`/`DoctorServiceImpl`、`DepartmentService`/`DepartmentServiceImpl`、`DataBaseUserDeatilsService`（Security 的 `UserDetailsService` 实现）、`AiConsultService`（system + messages 拼装、历史截断）、`ChatTurn`（一轮历史记录）
- `controller/AiConsultController.java`：问诊页面与 POST/GET 接口，含局部 `@ExceptionHandler` 统一返回 `Result`
- `domain/Result.java`：统一 JSON 响应 `code/msg/data`（从 2026-11-03 覆盖前快照恢复）
- `domain/Users.java`、`domain/Doctor.java`、`domain/Department.java`：Lombok `@Data`
- `templates/`：`index` / `login` / `main` / `doctorList` / `doctorQuery` / `departmentList`

## 前端资产（Material Design，全离线）

| 路径 | 作用 |
| --- | --- |
| `static/vendor/tailwindcss-3.4.16.js` | Tailwind Play 运行时本地副本（451 KB） |
| `static/vendor/md-material.config.js` | 主题扩展层：Material 色板、dp1–dp8 双层阴影、`cubic-bezier(0.4,0,0.2,1)` 缓动 |
| `static/vendor/md-roboto.css` | Roboto 400/500/700，base64 内嵌（496 KB），中文回退到 Microsoft YaHei |
| `static/css/md-material.css` | 组件层：涟漪、浮动标签、表格、app bar、焦点环、reduced-motion 降级 |

> 四个文件合计约 950 KB，换来断网可用。生产环境应改用 PostCSS 构建而非 Play CDN 运行时。

## 说明

- **Spring Security 6（`config/WebAuthConfig.java`，随 Boot 3.5.9）**：认证来源是 `DataBaseUserDeatilsService` → `UserMapper` 查 `sys_user` / `sys_user_role` / `sys_role`，密码由 BCrypt 校验；`ADMIN` 可进用户管理，医生增改限 `ADMIN`/`DOCTOR`，科室与医生列表三种角色都能看。`/`、`/login`、`/toLogin`、`/ai-consult`、`/api/public/**`、静态资源公开，其余路由需登录；CSRF 关闭（登录表单无 token）。注意 `/api/public/**` 匿名可调，会消耗模型网关额度，仅适合课程演示。
- **智能问诊**：模型无状态，多轮靠前端回传 `history`（成功轮次纯文本原文），后端用 `.system()` + `.messages()` 拼装，只保留最近 12 条历史，本次输入永远在最后。前端同时保存展示用 HTML 与回传用原文，错误轮次 `ok:false` 不进上下文。模板里的 CSRF meta 会在启用 CSRF 后自动随 fetch 请求头发送。
- 手工登录代码已清除：`UserService.login` / `UserServiceImpl.login` 的 `admin/123` 判断、`/logout2` 提示页都不再存在，登录与注销只有 Spring Security 一条路径；`queryUserByNameAndPassword` 等按明文查库的演示接口不受影响。
- **行为变化**：全站（除公开页）需要登录，未登录访问受保护路由会 302 到 `/login`；退出是真正的会话销毁。
- `DoctorMapper.xml#queryDoctorById` 用单参数 `#{doctorid}`（对应方法参数名 `doctorid`），若改成多个参数需加 `@Param`。
- 无全局 `GlobalExceptionHandler`，普通路由异常走 Spring Boot 默认处理；智能问诊控制器自带局部 `@ExceptionHandler`，统一返回 `Result`（`domain/Result` 已从 2026-11-03 覆盖前快照恢复）。
- 测试（共 35 个）：`Jsj2434ApplicationTests.contextLoads`（1）+ `DepartmentModuleTests`（7）+ `SecurityConfigTests`（15，原断言 `/login` 改为 `redirectedUrlPattern("**/login")`，兼容 Boot 3.5 绝对 URL 与 Boot 4 相对 URL）+ `AiConsultServiceTests`（5，桩模型截获消息，验证首轮 2 条、一轮历史 4 条、20 条历史截断到 14 条、脏历史过滤）+ `AiConsultControllerTests`（5，页面参数由真实上下文测试覆盖，这里测 POST/GET、空症状、异常兜底）+ `AiConsultSecurityTests`（2，问诊页与接口匿名可达）。AI 测试全部用桩 `ChatModel`，不联网、不消耗额度。
- 科室关联查询依赖 `doctor_info.department_id` 外键。`mybatis.sql` 已补 `doctor_department` 的 6 条科室种子数据、`dept_phone` 列，以及把 `department_id` 按 `department` 文本回填的 `UPDATE`；**用旧库升级时需手动执行这三段**（仅重导 `mybatis.sql` 会 `DROP` 重建全部表）。
- `doctor_info` 同时存在 `department`（历史文本列）与 `department_id`（外键）两套科室表达，关联查询只认后者，两者的口径应保持一致。
- 界面改造前的快照与回滚步骤见 [`bak/jsj2434-md-20261103-110723/ROLLBACK.md`](../bak/jsj2434-md-20261103-110723/ROLLBACK.md)。
