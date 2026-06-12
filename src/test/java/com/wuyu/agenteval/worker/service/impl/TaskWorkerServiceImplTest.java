package com.wuyu.agenteval.worker.service.impl;

import com.wuyu.agenteval.agent.config.AgentExecutionProperties;
import com.wuyu.agenteval.agent.runner.AgentRunResult;
import com.wuyu.agenteval.agent.runner.AgentRunner;
import com.wuyu.agenteval.agent.runner.AgentRunnerFactory;
import com.wuyu.agenteval.log.service.TaskLogService;
import com.wuyu.agenteval.report.service.TaskReportService;
import com.wuyu.agenteval.task.entity.AgentTaskEntity;
import com.wuyu.agenteval.task.enums.TaskStatus;
import com.wuyu.agenteval.task.mapper.AgentTaskMapper;
import com.wuyu.agenteval.task.service.TaskEventLogService;
import com.wuyu.agenteval.task.service.TaskStatusMachine;
import com.wuyu.agenteval.worker.config.WorkerProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TaskWorkerServiceImplTest {

    private AgentTaskMapper agentTaskMapper;
    private TaskLogService taskLogService;
    private TaskReportService taskReportService;
    private AgentRunnerFactory agentRunnerFactory;
    private TaskEventLogService taskEventLogService;
    private WorkerProperties workerProperties;
    private AgentExecutionProperties agentExecutionProperties;
    private TaskWorkerServiceImpl taskWorkerService;

    @BeforeEach
    void setUp() {
        agentTaskMapper = mock(AgentTaskMapper.class);
        taskLogService = mock(TaskLogService.class);
        taskReportService = mock(TaskReportService.class);
        agentRunnerFactory = mock(AgentRunnerFactory.class);
        taskEventLogService = mock(TaskEventLogService.class);
        workerProperties = new WorkerProperties();
        workerProperties.setWorkerId("worker-a");
        workerProperties.setLeaseSeconds(60);
        workerProperties.setMaxAttemptCount(3);
        agentExecutionProperties = new AgentExecutionProperties();
        agentExecutionProperties.setEnabled(true);
        agentExecutionProperties.setMode("mock");
        taskWorkerService = new TaskWorkerServiceImpl(
                agentTaskMapper,
                new TaskStatusMachine(),
                workerProperties,
                taskLogService,
                taskReportService,
                agentExecutionProperties,
                agentRunnerFactory,
                taskEventLogService
        );
    }

    @Test
    void workerShouldClaimQueuedTask() {
        when(agentTaskMapper.selectById(1L)).thenReturn(task(1L, TaskStatus.QUEUED, null, 0, 3));
        when(agentTaskMapper.update(isNull(), any())).thenReturn(1);

        boolean claimed = taskWorkerService.claimTask(1L);

        assertThat(claimed).isTrue();
        verify(agentTaskMapper).update(isNull(), any());
    }

    @Test
    void twoWorkersCannotBothClaimSameTask() {
        when(agentTaskMapper.selectById(1L)).thenReturn(task(1L, TaskStatus.QUEUED, null, 0, 3));
        when(agentTaskMapper.update(isNull(), any())).thenReturn(1).thenReturn(0);

        boolean firstClaimed = taskWorkerService.claimTask(1L);
        boolean secondClaimed = taskWorkerService.claimTask(1L);

        assertThat(firstClaimed).isTrue();
        assertThat(secondClaimed).isFalse();
        verify(agentTaskMapper, times(2)).update(isNull(), any());
    }

    @Test
    void heartbeatShouldRenewLeaseForCurrentWorkerTasks() {
        when(agentTaskMapper.update(isNull(), any())).thenReturn(2);

        taskWorkerService.heartbeatCurrentWorkerTasks();

        verify(agentTaskMapper).update(isNull(), any());
    }

    @Test
    void recoveryShouldRequeueExpiredTaskWhenAttemptsRemain() {
        AgentTaskEntity expired = task(1L, TaskStatus.RUNNING, "worker-a", 1, 3);
        expired.setLeaseUntil(LocalDateTime.now().minusSeconds(5));
        when(agentTaskMapper.selectList(any())).thenReturn(List.of(expired));
        when(agentTaskMapper.update(isNull(), any())).thenReturn(1).thenReturn(1);

        int recovered = taskWorkerService.recoverExpiredRunningTasks();

        assertThat(recovered).isEqualTo(1);
        verify(agentTaskMapper, times(2)).update(isNull(), any());
    }

    @Test
    void recoveryShouldMarkDeadWhenMaxAttemptsReached() {
        AgentTaskEntity expired = task(1L, TaskStatus.RUNNING, "worker-a", 3, 3);
        expired.setLeaseUntil(LocalDateTime.now().minusSeconds(5));
        when(agentTaskMapper.selectList(any())).thenReturn(List.of(expired));
        when(agentTaskMapper.update(isNull(), any())).thenReturn(1);

        int recovered = taskWorkerService.recoverExpiredRunningTasks();

        assertThat(recovered).isEqualTo(1);
        verify(agentTaskMapper).update(isNull(), any());
    }

    @Test
    void workerShouldExecuteThroughAgentRunnerAndWriteResult() {
        AgentTaskEntity running = task(1L, TaskStatus.RUNNING, "worker-a", 1, 3);
        AgentRunner agentRunner = mock(AgentRunner.class);
        when(agentRunnerFactory.getRunner(any())).thenReturn(agentRunner);
        when(agentRunner.run(any())).thenReturn(AgentRunResult.success(0, "ok", "report.json", 10L));
        when(agentTaskMapper.selectById(1L)).thenReturn(running, running);
        when(agentTaskMapper.update(isNull(), any())).thenReturn(1);

        taskWorkerService.executeClaimedTask(1L);

        verify(agentRunner).run(any());
        verify(agentTaskMapper).update(isNull(), any());
        verify(taskLogService, times(2)).appendLog(any(), any(), any(), any(), any());
    }

    private AgentTaskEntity task(Long id, TaskStatus status, String workerId, int attemptCount, int maxAttempts) {
        AgentTaskEntity task = new AgentTaskEntity();
        task.setId(id);
        task.setUserId(10L);
        task.setRequestId("req-" + id);
        task.setRepoUrl("https://example.com/repo.git");
        task.setBranchName("main");
        task.setTaskType("JAVA_MAVEN_TEST");
        task.setStatus(status.name());
        task.setWorkerId(workerId);
        task.setAttemptCount(attemptCount);
        task.setMaxAttempts(maxAttempts);
        task.setLeaseUntil(LocalDateTime.now().plusSeconds(60));
        return task;
    }
}
