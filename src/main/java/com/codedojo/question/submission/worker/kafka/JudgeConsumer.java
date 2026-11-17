package com.codedojo.question.submission.worker.kafka;

import com.codedojo.question.submission.worker.JudgeTaskProcessor;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;


/** 判题任务消费者（消费组 judge-workers，2 并发 = 2 分区）。 */
@Slf4j
@Component
@Profile("deploy")
public class JudgeConsumer {
    private final JudgeTaskProcessor processor;
    private final ObjectMapper objectMapper;

    public JudgeConsumer(JudgeTaskProcessor processor, ObjectMapper objectMapper) {
        this.processor = processor;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = JudgeConstants.TOPIC_JUDGE_JOBS, groupId = JudgeConstants.GROUP_JUDGE_WORKERS)
    public void onMessage(String message, Acknowledgment acknowledgment) {
        try {
            JudgeJobMessage job = objectMapper.readValue(message, JudgeJobMessage.class);
            processor.process(job.getSubmissionId());
        } catch (Exception e) {
            // 基础设施/反序列化异常：抛给 DefaultErrorHandler 重试 3 次后跳过
            log.error("judge job consume failed: {}", message, e);
            throw new RuntimeException("judge job consume failed: " + message, e);
        }
        acknowledgment.acknowledge();
    }

}
