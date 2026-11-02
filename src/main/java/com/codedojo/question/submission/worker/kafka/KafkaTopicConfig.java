package com.codedojo.question.submission.worker.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.TopicBuilder;

/**
 * 显式声明判题 topic：2 分区 = 判题并发 worker 数（消费组内分区数即最大并发）。
 * Spring Boot 自动配置的 KafkaAdmin 会按此 bean 建 topic。
 */
@Configuration
@Profile("deploy")
public class KafkaTopicConfig {

    @Bean
    public NewTopic judgeJobsTopic() {
        return TopicBuilder.name(JudgeConstants.TOPIC_JUDGE_JOBS)
                .partitions(2)
                .replicas(1)
                .build();
    }
}
