package com.codedojo.judge.kafka;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.model.entity.judge.Submission;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 判题任务生产者：submit 后发布 {submissionId} 消息；启动时兜底重扫未完成的提交。
 */
@Slf4j
@Component
public class JudgeProducer {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final SubmissionMapper submissionMapper;

    public JudgeProducer(KafkaTemplate<String, String> kafkaTemplate,
                         ObjectMapper objectMapper, SubmissionMapper submissionMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.submissionMapper = submissionMapper;
    }

    public void send(Long submissionId) {
        try {
            String json = objectMapper.writeValueAsString(new JudgeJobMessage(submissionId));
            kafkaTemplate.send(JudgeConstants.TOPIC_JUDGE_JOBS, json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("serialize judge job failed: " + submissionId, e);
        }
    }

    /**
     * 启动兜底：内存队列时代的重启丢提交缺陷由 Kafka 持久化 + 此重扫双保险解决。
     * 重复投递无害——消费端按 DB 终态幂等跳过。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void requeuePending() {
        List<Submission> pending = submissionMapper.selectList(new QueryWrapper<Submission>()
                .in("verdict", JudgeConstants.STATUS_QUEUED, JudgeConstants.STATUS_RUNNING));
        if (!pending.isEmpty()) {
            log.info("requeue pending submissions: {}", pending.size());
            pending.forEach(s -> send(s.getId()));
        }
    }
}
