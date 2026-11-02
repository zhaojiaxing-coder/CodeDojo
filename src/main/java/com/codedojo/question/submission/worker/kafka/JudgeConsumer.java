package com.codedojo.question.submission.worker.kafka;

import com.codedojo.question.submission.worker.JudgeTaskProcessor;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;


/**
 * 判题任务消费者（消费组 judge-workers，2 并发 = 2 分区）。
 *
 * 幂等消费（以 DB 为唯一真相）：
 * 1. 按 submissionId 重查 DB；
 * 2. 已是终态（status 非 queued/running）则直接跳过；
 * 3. 原子抢占：queued 或已过期的 running 才能拿到新的 worker token 与租约，
 *    0 行说明已被认领或仍有有效租约 → 跳过（重复消息只判一次）；
 * 4. 判题结果（明细 + 终态 + 题目状态）单事务写库成功后再手动提交 offset。
 */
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
