package com.zjsru.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 开启 Spring 定时任务。
 *
 * <p>定时邮件本身由 {@link com.zjsru.service.ScheduledMailService} 承担，
 * 该类受 {@code app.mail.schedule.enabled} 开关控制；这里无条件开启调度器，
 * 开关关闭时只是没有任务注册，不影响应用启动与测试。</p>
 */
@Configuration
@EnableScheduling
public class MailScheduleConfig {
}
