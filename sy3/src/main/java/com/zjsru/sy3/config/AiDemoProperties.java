package com.zjsru.sy3.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 智能预问诊演示开关配置：默认 false（提交态必须关闭）。
 */
@Data
@ConfigurationProperties(prefix = "app.ai")
public class AiDemoProperties {
    private boolean demoMode = false;
}
