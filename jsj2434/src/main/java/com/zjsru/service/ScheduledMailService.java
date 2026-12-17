package com.zjsru.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 定时邮件任务：按 cron 调用 {@link SendEmailService} 发送纯文本邮件。
 *
 * <p>默认关闭（{@code app.mail.schedule.enabled=false}），避免启动、
 * 跑测试或本地调试时误发邮件。开启前必须同时配置发件邮箱与收件人：</p>
 * <ul>
 *   <li>{@code MAIL_USERNAME} / {@code MAIL_AUTH_CODE}：QQ 邮箱与 SMTP 授权码；</li>
 *   <li>{@code MAIL_SCHEDULE_TO}：收件人；</li>
 *   <li>{@code MAIL_SCHEDULE_ENABLED=true}：打开定时任务；</li>
 *   <li>{@code MAIL_SCHEDULE_CRON}：可选，默认每天 09:00（Spring 6 段 cron）。</li>
 * </ul>
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "app.mail.schedule.enabled", havingValue = "true")
public class ScheduledMailService {

    static final String DEFAULT_SUBJECT = "定时提醒";
    static final String DEFAULT_TEXT = "这是一封由 jsj2434 定时任务发送的测试邮件。";

    private final SendEmailService sendEmailService;
    private final String to;
    private final String subject;
    private final String text;
    private final String from;

    public ScheduledMailService(
            SendEmailService sendEmailService,
            @Value("${app.mail.schedule.to:}") String to,
            @Value("${app.mail.schedule.subject:}") String subject,
            @Value("${app.mail.schedule.text:}") String text,
            @Value("${spring.mail.username:}") String from) {
        this.sendEmailService = sendEmailService;
        this.to = to;
        this.subject = hasText(subject) ? subject : DEFAULT_SUBJECT;
        this.text = hasText(text) ? text : DEFAULT_TEXT;
        this.from = from;
    }

    /**
     * 定时入口。cron 与 zone 都可通过配置覆盖。
     *
     * <p>发件人或收件人缺失时只记日志并跳过，不抛异常：
     * 这是后台任务，不能因为配置不完整把调度线程打挂。</p>
     */
    @Scheduled(cron = "${app.mail.schedule.cron:0 0 9 * * *}",
            zone = "${app.mail.schedule.zone:Asia/Shanghai}")
    public void sendScheduledEmail() {
        if (!hasText(from)) {
            log.warn("定时邮件跳过：未配置 spring.mail.username（MAIL_USERNAME）");
            return;
        }
        if (!hasText(to)) {
            log.warn("定时邮件跳过：未配置 app.mail.schedule.to（MAIL_SCHEDULE_TO）");
            return;
        }
        try {
            sendEmailService.sendSimpleEmail(to, subject, text);
            log.info("定时邮件已发送：to={} subject={}", to, subject);
        } catch (Exception e) {
            // 后台任务继续运行，失败原因保留在日志里
            log.error("定时邮件发送失败：to={} subject={}", to, subject, e);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
