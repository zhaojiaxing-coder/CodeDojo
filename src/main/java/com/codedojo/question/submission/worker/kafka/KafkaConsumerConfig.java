package com.codedojo.question.submission.worker.kafka;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * 判题消费者容器工厂：
 * - concurrency=2：与 topic 分区数一致，组内 2 个消费者各领 1 个分区
 * - AckMode.MANUAL：判题完成写库后再手动提交 offset（至少一次语义）
 * - DefaultErrorHandler：固定 2s 间隔重试 3 次，仍失败记录日志并跳过（保持 QUEUED 可人工重扫）
 */
@Slf4j
@Configuration
@Profile("deploy")
public class KafkaConsumerConfig {

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(
            ConsumerFactory<String, String> consumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setConcurrency(2);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL);
        factory.setCommonErrorHandler(new DefaultErrorHandler(
                (record, exception) -> log.error("judge message failed after retries, offset={}", record.offset(), exception),
                new FixedBackOff(2000L, 3)));
        return factory;
    }
}
