package com.codedojo.question.submission.worker.kafka;

import com.codedojo.question.submission.worker.JudgeTaskDispatcher;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 判题任务生产者：submit 后发布 {submissionId} 消息。 */
@Slf4j
@Component
@Profile("deploy")
public class JudgeProducer implements JudgeTaskDispatcher {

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

    /** 启动兜底与周期回收已统一由 StaleSubmissionRecoveryJob 承担：以前 local 与… */
}
