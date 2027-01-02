package com.zhidao.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.common.ApiResult;
import com.zhidao.observability.RateLimitFilter;
import com.zhidao.security.JwtAuthenticationFilter;
import com.zhidao.service.AdminScopeService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.core.Authentication;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.nio.charset.StandardCharsets;

/**
 * 安全配置。
 *
 * <p>三件事，每件都对应一个具体的坑：
 * <ol>
 *   <li><b>无状态</b>：{@code SessionCreationPolicy.STATELESS}。
 *       比赛要求单实例部署且不引 Redis（docs/10 D6），
 *       一开 session 就直接绑死在单机内存上</li>
 *   <li><b>关 CSRF</b>：没有 Cookie 会话，CSRF 无从谈起；
 *       留着它反而会让所有 POST 接口 403</li>
 *   <li><b>401 也要返回统一响应体</b>：默认的 Spring 错误页是 HTML，
 *       前端 {@code res.json()} 会直接解析失败，表现为"点了没反应"</li>
 * </ol>
 */
@Configuration
public class SecurityConfig {

    /**
     * 401/403 的响应体由这个 mapper 序列化。
     *
     * <p><b>必须用 Spring 容器里的那个 bean，不能自己 new</b>：
     * 裸 {@code new ObjectMapper()} 没注册 JavaTimeModule，
     * 序列化 {@code ApiResult.timestamp}（LocalDateTime）时直接抛
     * InvalidDefinitionException —— 结果是 401 变成一个空的 401，
     * 前端 res.json() 照样炸。这个坑是集成测试抓出来的。
     */
    private final ObjectMapper objectMapper;

    public SecurityConfig(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    private boolean hasAuthority(Authentication authentication, String authority) {
        return authentication != null && authentication.isAuthenticated() && authentication.getAuthorities().stream()
                .anyMatch(granted -> authority.equals(granted.getAuthority()));
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        // BCrypt 自带盐，同一密码每次哈希都不同 —— 种子数据里的哈希只是它的一种
        return new BCryptPasswordEncoder();
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    public SecurityFilterChain filterChain(HttpSecurity http, JwtAuthenticationFilter jwtFilter,
                                           RateLimitFilter rateLimitFilter, AdminScopeService adminScope)
            throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(AbstractHttpConfigurer::disable) // 同源部署，BFF 在另一个端口时由 Vite 代理
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(h -> h.frameOptions(f -> f.sameOrigin())) // H2 控制台是 iframe
                .authorizeHttpRequests(auth -> auth
                        /*
                         * 号源查询**不需要登录**。
                         *
                         * 理由：
                         *   · 号源是公开信息，不是患者隐私 ——
                         *     医院大厅的屏上就挂着，没有保护的必要
                         *   · AI 排程（BFF 的 Scheduler Agent）要能匿名查询，
                         *     否则用户必须先登录才能问"有没有号"，
                         *     而导诊的主场景恰恰是从未注册的新患者
                         *
                         * 注意只放行 **GET**。下单（POST /api/bookings）
                         * 仍需登录 —— 那是写操作，要能追溯到人。
                         * 用独立的 requestMatchers 精确区分，不整段放行。
                         */
                        /*
                         * 院内导航**不需要登录**。
                         *
                         * 理由：患者站在门诊楼里找不着抽血窗口时，
                         * 让他先登录是荒谬的 —— 这是整个系统里最急的一刻。
                         * 导航数据本身是院方公开信息（楼层索引牌上就有），
                         * 谈不上隐私。
                         *
                         * 只放行 GET：导航是只读的。
                         * 将来如果要支持"院方维护地点数据"，那是写操作，
                         * 走的是另一套权限（院方后台），不该挂在这个前缀下。
                         */
                        .requestMatchers(HttpMethod.GET, "/api/bookings/slots", "/api/bookings/hospitals", "/api/bookings/doctors")
                        .permitAll()
                        /*
                         * 院区目录与接入清单**也不需要登录**。
                         *
                         * 目录（编码 + 展示名 + 开设科室）和号源是同一种东西：
                         * 院方公开信息，大厅屏上就挂着。不放行的话，
                         * 前端上传病历时连"选哪家园区"都填不出来。
                         *
                         * 接入清单（字段说明）更是给医院信息科看的公开文档 ——
                         * 让对接方先注册一个账号才能看到"要准备哪些字段"，
                         * 是最没必要的门槛。里面没有任何患者数据或密钥。
                         */
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/bookings/hospitals/catalog",
                                "/api/bookings/integration-contract",
                                "/api/bookings/integration-spec",
                                "/api/bookings/integration-smoke-tests")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/nav/**")
                        .permitAll()
                        /*
                         * 医院/科室/医生目录是公开信息：未登录用户也可以浏览医院、
                         * 科室介绍与医生资料（大作业「首页浏览」要求）。
                         * 只放行 GET；预约、咨询等写操作仍要求登录。
                         * 院内公开资源与已发布周报同理。
                         */
                        .requestMatchers(HttpMethod.GET, "/api/directory/**")
                        .permitAll()
                        /*
                         * 内置循证知识库**只读公开**：与迁移前的 Node BFF 一致，
                         * 管理端「导诊知识库」只读浏览页不要求携带 JWT。
                         * 只放行 GET；知识库的写入/运营仍走 /api/admin/knowledge/**。
                         */
                        .requestMatchers(HttpMethod.GET, "/api/kb")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/services/resources", "/api/services/resources/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/weekly-reports", "/api/weekly-reports/**")
                        .permitAll()
                        /*
                         * 健康探针**不需要登录**。
                         *
                         * 调用方不是人，是 K8s livenessProbe / 负载均衡 / 监控系统，
                         * 它们手里没有、也拿不到 JWT。要求鉴权的后果不是"更安全"，
                         * 而是探针恒失败 → 容器被反复重启 —— 比不探活严重得多。
                         *
                         * "放行"不等于"公开细节"：
                         * application.yml 里 endpoint.health.show-details=when-authorized，
                         * 匿名只能拿到 {"status":"UP"} 这种没有信息量的结果，
                         * 数据库连通性、磁盘水位等细节仍要登录。
                         * 暴露的端点也只有 health/info/metrics，
                         * env / heapdump 这类会吐出基础设施信息的没开。
                         *
                         * 写成 HttpMethod.GET 而不是裸路径：写明方法，
                         * 万一将来加了写操作的 actuator 端点，不至于跟着一起裸奔。
                         * 用 /actuator/health/** 是为了让 /actuator/health/liveness、
                         * /readiness 这两个 K8s 专用分组也能匿名访问 ——
                         * 它们同样只回一个 state，不涉及任何业务数据。
                         *
                         * 刻意**不放行** /actuator/info 与 /actuator/metrics：
                         * 探针只需要 health；metrics 里有 JVM/HTTP 明细，
                         * 给匿名访问没有必要。需要排障时带 JWT 就能看。
                         */
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**")
                        .permitAll()
                        /*
                         * 院方调用的接口不经过 JWT。
                         *
                         * 调用方是院方服务器，不是患者，没有用户身份可言。
                         * 它们有自己的认证：appKey + HMAC 签名，在
                         * HisIngestService 里校验。
                         *
                         * **必须逐个列举，不能用 /api/his/****：
                         * 患者端的三个接口（访问记录 / 匹配码 / 自动授权开关）
                         * 也是 /api/his 前缀，但它们查的是患者自己的数据，
                         * 必须带 JWT。用通配会把它们一起放行，
                         * 结果是任何人都能读到别人的访问记录。
                         *
                         * 注意：permitAll 只表示"JWT 过滤器不拦"，
                         * 不代表"无认证"。真正的门禁在 HisController 里 ——
                         * 验签失败一律 401。
                         */
                        .requestMatchers(
                                "/api/his/places",
                                "/api/his/sign",
                                "/api/his/patient-report",
                                "/api/his/patient-report/archived",
                                "/api/his/queue-snapshot",
                                "/api/his/queue-call")
                        .permitAll()
                        /* 模拟院区接口（@Profile("hospital-sim")）：调用方用 HMAC 自校验，不经过 JWT */
                        .requestMatchers("/sim/hospital/**")
                        .permitAll()
                        /*
                         * 预留接口：医生端预问诊摘要。
                         *
                         * **permitAll 只是「不拦 JWT」，不等于「无认证」。**
                         * 真实的门禁是 URL 路径里的那个一次性 token，将来在
                         * DoctorBriefController 里校验（一次性、短期、只读、只回脱敏摘要）。
                         * 之所以不能要求患者 JWT：医生不会、也不该注册患者账号。
                         *
                         * 当前该接口恒定返回 501 且不读取 token，
                         * 因此放行不会泄露任何数据 —— 它连数据库都不碰。
                         * 实现时必须先补 token 校验再考虑放开到什么程度，
                         * 绝不能因为「反正现在 501」而把这一步忘掉。
                         */
                        .requestMatchers("/api/doctor/brief/**")
                        .permitAll()
                        /*
                         * ==================== 管理端 / 医生端边界 ====================
                         *
                         * <b>前端隐藏入口不算权限。</b> 管理页的菜单、按钮、
                         * 路由守卫都只是"别让用户误点"，任何人打开开发者工具、
                         * 或者直接 curl，都能绕过它们。真正的边界只在这里：
                         * 请求进不了 Controller，页面上写什么都无所谓。
                         *
                         * /api/admin/** 一律 ADMIN。管理端能改用户角色、能删院区、
                         * 能发全院公告 —— 这些操作的影响面是"所有患者"，
                         * 不能再用 authenticated() 糊过去。
                         *
                         * /api/doctor/patients/** 放 DOCTOR 与 ADMIN：
                         * 医生工作台要查患者档案；管理员在没有医生账号的环境里
                         * 需要能核对同一份数据。患者（ROLE_PATIENT）打这个前缀
                         * 仍是 403 —— 患者只能看自己的数据，走 /api/patient/**。
                         *
                         * 顺序：这两条必须放在下面任何更宽松的规则之前。
                         * Spring Security 按声明顺序取第一条匹配，
                         * 后面的规则对已经命中的请求不再生效。
                         */
                        .requestMatchers("/api/admin/scope",
                                "/api/admin/stats/overview", "/api/admin/stats/bookings-trend",
                                "/api/admin/stats/departments", "/api/admin/stats/medicines",
                                "/api/admin/hospitals/**", "/api/admin/places/**",
                                "/api/admin/departments/**", "/api/admin/doctors/**",
                                "/api/admin/doctor-schedules/**", "/api/admin/notices/**",
                                "/api/admin/his/**")
                        .hasRole("ADMIN")
                        .requestMatchers("/api/admin/**")
                        .access((authn, context) -> new AuthorizationDecision(
                                hasAuthority(authn.get(), "ROLE_ADMIN") && adminScope.current().platform()))
                        .requestMatchers("/api/doctor/patients/**", "/api/doctor/consultations/**",
                                "/api/doctor/queue/**", "/api/doctor/care/**")
                        .access((authn, context) -> {
                            Authentication authentication = authn.get();
                            return new AuthorizationDecision(hasAuthority(authentication, "ROLE_DOCTOR")
                                    || (hasAuthority(authentication, "ROLE_ADMIN") && adminScope.current().platform()));
                        })
                        /*
                         * 协议接口放行：注册页在未登录状态就要展示协议，
                         * 要求先登录会形成循环依赖。协议文本是公开的运营内容。
                         */
                        .requestMatchers(HttpMethod.GET, "/api/agreements", "/api/agreements/**")
                        .permitAll()
                        /*
                         * AI 导诊对话：公开入口，与迁移前的 Node BFF /api/chat 一致
                         * （那侧只做 IP 限流、不强制登录）。导诊是未注册患者也能用的
                         * 第一接触点，要求先登录会挡住最需要它的人。
                         */
                        .requestMatchers(HttpMethod.POST, "/api/chat")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/chat/health")
                        .permitAll()
                        /*
                         * 其余 AI 能力：与迁移前 Node BFF 的可见性保持一致。
                         *
                         * BFF 时代这些路由挂在 BFF 自己身上，不经过 Spring Security，
                         * 前端也是裸 fetch（不带 Authorization）。迁移后若按默认策略要求登录，
                         * 设置页读写 Key、报告识图、术语解释会整片 401 —— 功能等于没迁过来。
                         *
                         * 逐条对应（都是匿名可用，没有用户数据，只有调用方自己的输入）：
                         *   /api/llm-config  运行时 Key 配置；读接口只回显 hasKey，从不回显 Key
                         *   /api/ocr/**      报告图片识别（体积上限在 Controller 里）
                         *   /api/report/**   化验单术语通俗解释
                         *   /api/ai/**       模型接入最小验证（答辩演示用探针）
                         *
                         * 已知取舍：这些端点会消耗模型额度，公网部署前必须补 IP 限流与登录态，
                         * 与 docs/18「Key 管理重设计」一节记录的风险项一致。
                         */
                        .requestMatchers("/api/llm-config/**", "/api/ocr/**", "/api/report/**", "/api/ai/**")
                        .permitAll()
                        /*
                         * 运行指标：默认匿名可读（探针/答辩现场直接 curl），
                         * 但**只有聚合值**，不含任何用户文本。要收回时把这一条改成
                         * hasRole("ADMIN") 即可，不需要动别处。
                         *
                         * 注意这里必须单独列 /api/health/metrics ——
                         * 下面的 "/api/health" 是精确匹配，不覆盖子路径，
                         * 漏了这一行会得到一个 401，而功能看起来"没做"。
                         */
                        .requestMatchers(HttpMethod.GET, "/api/health/metrics")
                        .permitAll()
                        .requestMatchers(
                                "/api/auth/**",
                                "/api/health",
                                "/h2-console/**",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/doc.html",
                                "/webjars/**"
                        ).permitAll()
                        /*
                         * 前端静态产物与 SPA 路由（BFF 下线后由后端同源托管）。
                         *
                         * 放行所有「非 /api 的 GET」：这类请求只会命中 index.html、
                         * /assets/** 或前端路由（/chat、/records、/admin/* 等），
                         * 本身不含任何数据；真正的数据接口都在 /api 后面，仍逐条鉴权。
                         *
                         * 为什么必须放行：不放行的话未登录用户连登录页都加载不出来
                         * （整页 401 JSON 白屏），而该出现的 401 应该来自 /api，不是来自 HTML。
                         */
                        .requestMatchers(request -> "GET".equalsIgnoreCase(request.getMethod())
                                && !request.getRequestURI().startsWith("/api"))
                        .permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) ->
                                writeJson(res, HttpStatus.UNAUTHORIZED, 40100, "请先登录"))
                        .accessDeniedHandler((req, res, ex) ->
                                writeJson(res, HttpStatus.FORBIDDEN, 40300, "没有访问权限"))
                )
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                /*
                 * 限流放在 JWT 之后：401 该由认证层先给，而不是先被限流挡成 429 ——
                 * 反过来会让"令牌过期"看起来像"被限流了"，排查方向直接跑偏。
                 */
                .addFilterAfter(rateLimitFilter, JwtAuthenticationFilter.class);

        return http.build();
    }

    /** 把统一响应体写进 401/403，避免前端拿到一坨 HTML */
    private void writeJson(jakarta.servlet.http.HttpServletResponse res,
                           HttpStatus status, int code, String message) throws java.io.IOException {
        res.setStatus(status.value());
        res.setContentType("application/json;charset=UTF-8");
        res.getOutputStream().write(
                objectMapper.writeValueAsString(ApiResult.fail(code, message))
                        .getBytes(StandardCharsets.UTF_8));
    }
}
