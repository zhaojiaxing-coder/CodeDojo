package com.codedojo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * @EnableScheduling 目前只服务于一件事：{@code StaleSubmissionRecoveryJob} 必须周期跑，
 * 否则「租约还在未来的崩溃任务」要等到下次重启才被回收。
 */
@SpringBootApplication
@EnableScheduling
public class CodeDojoApplication {

    public static void main(String[] args) {
        SpringApplication.run(CodeDojoApplication.class, args);
    }

}
