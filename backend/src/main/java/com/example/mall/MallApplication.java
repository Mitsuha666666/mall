package com.example.mall;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 启动类 —— 整个程序的入口。
 *
 * 规矩：它必须待在所有业务代码的"最外层包"（com.example.mall），
 * 因为 Spring 默认只扫描【启动类所在包及其子包】，
 * 放对了位置，com.example.mall.config、com.example.mall.demo 里的类才会被自动发现。
 */
@SpringBootApplication
@EnableScheduling   // Phase 5: 开启定时任务（秒杀队列消费者靠它驱动）
public class MallApplication {

    public static void main(String[] args) {
        SpringApplication.run(MallApplication.class, args);
    }
}
