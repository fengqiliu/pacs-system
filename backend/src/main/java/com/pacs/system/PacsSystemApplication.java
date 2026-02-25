package com.pacs.system;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * PACS 医学影像系统主启动类
 */
@SpringBootApplication
@EnableConfigurationProperties
public class PacsSystemApplication {

    public static void main(String[] args) {
        SpringApplication.run(PacsSystemApplication.class, args);
    }
}
