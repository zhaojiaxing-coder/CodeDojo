package com.codedojo.judge.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 判题任务生产者：submit 后发布 {submissionId} 消息。
 * 未完成提交的启动兜底与周期回收不在这里，统一由 {@code StuckSubmissionReaper} 负责。
 */
@Slf4j
@Component
@Profile("deploy")
public class JudgeProducer implements com.codedojo.judge.JudgeTaskDispatcher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public JudgeProducer(KafkaTemplate<String, String> kafkaTemplate,
                         ObjectMapper objectMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void dispatch(Long submissionId) {
        try {
            String json = objectMapper.writeValueAsString(new JudgeJobMessage(submissionId));
            kafkaTemplate.send(JudgeConstants.TOPIC_JUDGE_JOBS, json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("serialize judge job failed: " + submissionId, e);
        }
    }

    public void send(Long submissionId) {
        dispatch(submissionId);
    }

    /**
     * 启动兜底与周期回收已统一由 {@code StuckSubmissionReaper} 承担：以前 local 与 deploy
     * 各写一份 requeuePending，逻辑会漂移，而且用实体做 UPDATE 时 worker_token/lease_until
     * 在 MyBatis-Plus 默认字段策略下压根没被写回 NULL。
     */
}
