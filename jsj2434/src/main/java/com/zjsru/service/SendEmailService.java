package com.zjsru.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;

/**
 * 邮件发送服务（指导书环节二：简单文本邮件）。
 * Boot 3 下 SimpleMailMessage / JavaMailSenderImpl 的包名与 Boot 2 一致，
 * 无需使用 jakarta.mail.*，只有后面环节三/四的 MimeMessage 才需要换包。
 */
@Service
public class SendEmailService {

    @Autowired
    private JavaMailSenderImpl mailSender;

    /** 从配置文件读取发件人地址，避免硬编码 */
    @Value("${spring.mail.username}")
    private String from;

    /**
     * 发送纯文本邮件。
     *
     * @param to      收件人地址
     * @param subject 邮件主题
     * @param content    纯文本正文
     */
    public void sendSimpleEmail(String to, String subject, String content) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(content);
        mailSender.send(message);
        System.out.println("邮件发送成果");
//        try {
//            mailSender.send(message);
//            System.out.println("纯文本邮件发送成功");
//        } catch (MailException e) {
//            // 指导书原样：只打印不抛出。排障时可临时改为 throw new RuntimeException(e)。
//            System.out.println("纯文本邮件发送失败 " + e.getMessage());
//            e.printStackTrace();
//        }
    }
}
