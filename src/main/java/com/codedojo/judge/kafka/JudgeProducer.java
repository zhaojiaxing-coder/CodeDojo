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
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.time.LocalDateTime;

/**
 * 判题任务生产者：submit 后发布 {submissionId} 消息；启动时兜底重扫未完成的提交。
 */
@Slf4j
@Component
@Profile("deploy")
public class JudgeProducer implements com.codedojo.judge.JudgeTaskDispatcher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final SubmissionMapper submissionMapper;

    public JudgeProducer(KafkaTemplate<String, String> kafkaTemplate,
                         ObjectMapper objectMapper, SubmissionMapper submissionMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.submissionMapper = submissionMapper;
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
     * 启动兜底：只把没有租约或租约已过期的 running 提交重置为 queued，
     * 再统一重投 queued 消息。有效租约不会被滚动发布误抢，消费端再用 token 做最终保护。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void requeuePending() {
        Submission reset = new Submission();
        reset.setStatus(JudgeConstants.STATUS_QUEUED);
        reset.setWorkerToken(null);
        reset.setLeaseUntil(null);
        submissionMapper.update(reset, new QueryWrapper<Submission>()
                .eq("status", JudgeConstants.STATUS_RUNNING)
                .and(w -> w.isNull("lease_until").or().le("lease_until", LocalDateTime.now())));
        List<Submission> pending = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("status", JudgeConstants.STATUS_QUEUED));
        if (!pending.isEmpty()) {
            log.info("requeue pending submissions: {}", pending.size());
            pending.forEach(s -> send(s.getId()));
        }
    }
}
