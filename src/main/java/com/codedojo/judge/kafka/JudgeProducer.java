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
     * 启动兜底：先把卡在 running 的提交重置为 queued（旧进程已死，running 必然是无主任务），
     * 再统一重投 queued 消息。消费端用 queued→running 原子抢占保证同一提交只被认领一次。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void requeuePending() {
        Submission reset = new Submission();
        reset.setVerdict(JudgeConstants.STATUS_QUEUED);
        submissionMapper.update(reset, new QueryWrapper<Submission>()
                .eq("verdict", JudgeConstants.STATUS_RUNNING));
        List<Submission> pending = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("verdict", JudgeConstants.STATUS_QUEUED));
        if (!pending.isEmpty()) {
            log.info("requeue pending submissions: {}", pending.size());
            pending.forEach(s -> send(s.getId()));
        }
    }
}
