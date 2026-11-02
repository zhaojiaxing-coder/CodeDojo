package com.codedojo.question.submission.worker.kafka;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 判题任务消息：消息只作"触发器"，判题数据一律以 DB 为准（消费端重查）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class JudgeJobMessage {

    private Long submissionId;
}
