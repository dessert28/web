package com.zjsru.sy3;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 智能预问诊与门诊预约挂号系统启动类。
 */
@SpringBootApplication
@MapperScan("com.zjsru.sy3.mapper")
@ConfigurationPropertiesScan
public class Sy3Application {

    public static void main(String[] args) {
        SpringApplication.run(Sy3Application.class, args);
    }
}
