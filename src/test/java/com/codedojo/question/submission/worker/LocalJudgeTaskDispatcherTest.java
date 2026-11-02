package com.codedojo.question.submission.worker;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.submission.model.entity.Submission;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/**
 * 本地判题重试耗尽之后的收尾。
 *
 * <p>此前第三次失败只 {@code log.error} 然后 return，行仍停在 queued。在有了周期回收器
 * （StuckSubmissionReaper）之后这变得更糟：每 60 秒被重投一次、每轮再失败三次，
 * 永远不收敛，而用户端只看到「排队中」。
 */
class LocalJudgeTaskDispatcherTest {

    @Test
    @DisplayName("重试耗尽：写终态 failure_reason=SYSTEM_ERROR，而不是留在 queued")
    @SuppressWarnings("unchecked")
    void marksSystemFailureAfterRetriesExhausted() {
        JudgeTaskProcessor processor = mock(JudgeTaskProcessor.class);
        doThrow(new RuntimeException("judge infra down")).when(processor).process(anyLong());
        SubmissionMapper mapper = mock(SubmissionMapper.class);
        LocalJudgeTaskDispatcher dispatcher = new LocalJudgeTaskDispatcher(processor, mapper);

        dispatcher.dispatch(7L);

        ArgumentCaptor<UpdateWrapper<Submission>> captor = ArgumentCaptor.forClass(UpdateWrapper.class);
        // 三次尝试之间有退避 sleep，给足时间
        verify(mapper, timeout(20_000).atLeastOnce()).update(isNull(), captor.capture());

        List<String> sets = captor.getAllValues().stream().map(UpdateWrapper::getSqlSet).toList();
        List<Object> values = captor.getAllValues().stream()
                .flatMap(wrapper -> wrapper.getParamNameValuePairs().values().stream()).toList();
        assertThat(sets).as("必须有一条 UPDATE 显式写 failure_reason").anyMatch(paramNames -> paramNames.contains("failure_reason"));
        assertThat(values).as("终态原因必须是 SYSTEM_ERROR").contains("SYSTEM_ERROR");
    }
}
