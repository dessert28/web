package com.zjsru.sy3.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjsru.sy3.domain.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Spring Security 6 安全配置：
 * <ul>
 *   <li>开启 CSRF 防护（表单使用 _csrf 隐藏域，fetch 使用 X-CSRF-TOKEN 请求头）</li>
 *   <li>严格执行游客 / PATIENT / DOCTOR / ADMIN 角色权限矩阵</li>
 *   <li>使用 SavedRequest 支持未登录访问受限页面后自动回跳原地址</li>
 * </ul>
 */
@Slf4j
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class WebAuthConfig {

    private final AiDemoProperties aiDemoProperties;
    private final ObjectMapper objectMapper;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        HttpSessionRequestCache requestCache = new HttpSessionRequestCache();

        http
                .requestCache(cache -> cache.requestCache(requestCache))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(
                            "/", "/index", "/login",
                            "/css/**", "/vendor/**", "/webjars/**",
                            "/favicon.ico", "/error", "/error/**"
                    ).permitAll();

                    if (aiDemoProperties.isDemoMode()) {
                        log.warn("app.ai.demo-mode=true：问诊与模型设置当前对游客放行（仅限课堂演示）");
                        auth.requestMatchers(
                                "/ai-consult", "/api/public/ai/consult",
                                "/ai-settings", "/api/llm-config/**"
                        ).permitAll();
                    } else {
                        auth.requestMatchers(
                                "/ai-consult", "/api/public/ai/consult",
                                "/ai-settings", "/api/llm-config/**"
                        ).authenticated();
                    }

                    // 预约提交、取消与个人预约仅患者可用
                    auth.requestMatchers(
                            "/appointment/create",
                            "/appointment/my",
                            "/api/appointment/**"
                    ).hasRole("PATIENT");

                    // 医生工作台仅医生与管理员可用
                    auth.requestMatchers(
                            "/doctor/workbench",
                            "/api/doctor/**"
                    ).hasAnyRole("DOCTOR", "ADMIN");

                    // 科室详情与医生详情需登录
                    auth.requestMatchers(
                            "/department/**",
                            "/doctor/**"
                    ).hasAnyRole("PATIENT", "DOCTOR", "ADMIN");

                    auth.anyRequest().authenticated();
                })
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .usernameParameter("username")
                        .passwordParameter("password")
                        .successHandler(savedRequestAwareSuccessHandler(requestCache))
                        .failureHandler(loggingFailureHandler())
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .permitAll()
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            if (isApiRequest(request)) {
                                writeJson(response, HttpServletResponse.SC_UNAUTHORIZED,
                                        Result.fail("登录状态已失效，请先登录后再试"));
                            } else {
                                requestCache.saveRequest(request, response);
                                response.sendRedirect(request.getContextPath() + "/login");
                            }
                        })
                        .accessDeniedHandler((request, response, deniedException) -> {
                            log.warn("访问被拒绝(403) user={} uri={}",
                                    request.getRemoteUser(), request.getRequestURI());
                            if (isApiRequest(request)) {
                                writeJson(response, HttpServletResponse.SC_FORBIDDEN,
                                        Result.fail("无权执行该操作"));
                            } else {
                                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                                request.getRequestDispatcher("/error/403").forward(request, response);
                            }
                        })
                );

        return http.build();
    }

    private AuthenticationSuccessHandler savedRequestAwareSuccessHandler(HttpSessionRequestCache requestCache) {
        return (request, response, authentication) -> {
            String role = authentication.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .filter(a -> a.startsWith("ROLE_"))
                    .map(a -> a.substring("ROLE_".length()))
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse("PATIENT");

            SavedRequest saved = requestCache.getRequest(request, response);
            if (saved != null) {
                String targetUrl = saved.getRedirectUrl();
                requestCache.removeRequest(request, response);
                log.info("用户登录成功并回跳原地址 user={} role={} target={}",
                        authentication.getName(), role, targetUrl);
                response.sendRedirect(targetUrl);
                return;
            }

            String fallback = "DOCTOR".equals(role) ? "/doctor/workbench" : "/";
            log.info("用户登录成功 user={} role={} target={}", authentication.getName(), role, fallback);
            response.sendRedirect(request.getContextPath() + fallback);
        };
    }

    private AuthenticationFailureHandler loggingFailureHandler() {
        return (request, response, exception) -> {
            String username = request.getParameter("username");
            log.warn("用户登录失败 username={} reason={}", username, exception.getMessage());
            response.sendRedirect(request.getContextPath() + "/login?error");
        };
    }

    private boolean isApiRequest(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String ctx = request.getContextPath();
        String path = (ctx != null && !ctx.isEmpty() && uri.startsWith(ctx))
                ? uri.substring(ctx.length())
                : uri;
        if (path.startsWith("/api/")) {
            return true;
        }
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains(MediaType.APPLICATION_JSON_VALUE)
                && !accept.contains(MediaType.TEXT_HTML_VALUE);
    }

    private void writeJson(HttpServletResponse response, int status, Result<?> result) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(result));
    }
}
