package com.zjsru.mail;

import com.zjsru.service.SendEmailService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 指导书 3.2：简单文本邮件发送测试（严格按指导书，去掉开关）。
 *
 * <p>注意：每次运行本测试都会真实发出一封邮件。
 * 收件人按指导书写死为字符串，请改成你自己的邮箱（发件人是 2279701345@qq.com，
 * 这里填另一个自己的邮箱即可，让收件人与发件人不同）。
 */
@SpringBootTest
public class SendMailTest {

    @Autowired
    private SendEmailService sendEmailService;

    @Test
    public void sendSimpleMailTest() {
        String to = "你的收件邮箱@qq.com"; // TODO 改成你自己的邮箱
        String subject = "【jsj244褚佳滢202406316102】";
        String text = "Spring Boot纯文本邮件发送内容测试.....";

        sendEmailService.sendSimpleEmail(to, subject, text);
    }
}
