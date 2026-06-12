package com.wuyu.agenteval.worker.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.wuyu.agenteval.agent.config.AgentExecutionProperties;
import com.wuyu.agenteval.agent.runner.AgentRunRequest;
import com.wuyu.agenteval.agent.runner.AgentRunResult;
import com.wuyu.agenteval.agent.runner.AgentRunner;
import com.wuyu.agenteval.agent.runner.AgentRunnerFactory;
import com.wuyu.agenteval.agent.runner.AgentType;
import com.wuyu.agenteval.log.enums.TaskLogEventType;
import com.wuyu.agenteval.log.enums.TaskLogLevel;
import com.wuyu.agenteval.log.service.TaskLogService;
import com.wuyu.agenteval.report.service.TaskReportService;
import com.wuyu.agenteval.task.entity.AgentTaskEntity;
import com.wuyu.agenteval.task.enums.TaskEvent;
import com.wuyu.agenteval.task.enums.TaskStatus;
import com.wuyu.agenteval.task.mapper.AgentTaskMapper;
import com.wuyu.agenteval.task.service.TaskEventLogService;
import com.wuyu.agenteval.task.service.TaskStatusMachine;
import com.wuyu.agenteval.worker.config.WorkerProperties;
import com.wuyu.agenteval.worker.service.TaskWorkerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class TaskWorkerServiceImpl implements TaskWorkerService {

    private static final int EXPIRED_SCAN_LIMIT = 100;
    private static final int MAX_TASK_ERROR_LENGTH = 1000;

    private final AgentTaskMapper agentTaskMapper;
    private final TaskStatusMachine taskStatusMachine;
    private final WorkerProperties workerProperties;
    private final TaskLogService taskLogService;
    private final TaskReportService taskReportService;
    private final AgentExecutionProperties agentExecutionProperties;
    private final AgentRunnerFactory agentRunnerFactory;
    private final TaskEventLogService taskEventLogService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean claimTask(Long taskId) {
        if (taskId == null) {
            return false;
        }

        AgentTaskEntity taskEntity = agentTaskMapper.selectById(taskId);
        if (taskEntity == null) {
            return false;
        }

        TaskStatus currentStatus = TaskStatus.fromValue(taskEntity.getStatus());
        if (currentStatus != TaskStatus.QUEUED) {
            return false;
        }

        int currentAttempt = taskEntity.getAttemptCount() == null ? 0 : taskEntity.getAttemptCount();
        int maxAttempt = normalizeMaxAttemptCount(taskEntity);
        LocalDateTime now = LocalDateTime.now();
        if (currentAttempt >= maxAttempt) {
            taskStatusMachine.checkTransit(TaskStatus.QUEUED, TaskStatus.DEAD);
            int deadUpdated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                    .eq("id", taskId)
                    .eq("status", TaskStatus.QUEUED.name())
                    .set("status", TaskStatus.DEAD.name())
                    .set("finished_at", now)
                    .set("error_message", "max attempt reached before claim")
                    .set("last_error", "max attempt reached before claim")
                    .set("worker_id", null)
                    .set("lease_until", null)
                    .set("heartbeat_at", null)
                    .setSql("version = version + 1"));
            if (deadUpdated == 1) {
                log.warn("Task {} moved to DEAD before claim because attempt_count >= max_attempt_count", taskId);
                appendTaskLogSafely(
                        taskId,
                        TaskLogLevel.ERROR.name(),
                        TaskLogEventType.TASK_TIMEOUT.name(),
                        "Task dead because max attempt reached before claim",
                        null
                );
                recordTaskEventSafely(taskId, taskEntity.getUserId(), TaskEvent.MARK_DEAD,
                        TaskStatus.QUEUED, TaskStatus.DEAD, null, "max attempt reached before claim");
            }
            return false;
        }

        taskStatusMachine.checkTransit(TaskStatus.QUEUED, TaskStatus.RUNNING);
        LocalDateTime leaseUntil = now.plusSeconds(Math.max(1, workerProperties.getLeaseSeconds()));
        int updated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("status", TaskStatus.QUEUED.name())
                .lt("attempt_count", maxAttempt)
                .set("status", TaskStatus.RUNNING.name())
                .set("worker_id", workerProperties.getWorkerId())
                .set("lease_until", leaseUntil)
                .set("heartbeat_at", now)
                .set("last_error", null)
                .setSql("started_at = IFNULL(started_at, NOW())")
                .setSql("attempt_count = attempt_count + 1")
                .setSql("version = version + 1"));
        if (updated == 1) {
            appendTaskLogSafely(
                    taskId,
                    TaskLogLevel.INFO.name(),
                    TaskLogEventType.WORKER_CLAIMED.name(),
                    "Task claimed by worker " + workerProperties.getWorkerId(),
                    workerProperties.getWorkerId()
            );
            recordTaskEventSafely(taskId, taskEntity.getUserId(), TaskEvent.CLAIM,
                    TaskStatus.QUEUED, TaskStatus.RUNNING, workerProperties.getWorkerId(),
                    "Task claimed by worker " + workerProperties.getWorkerId());
        }
        return updated == 1;
    }

    @Override
    public boolean claimTaskWithRetry(Long taskId) {
        if (taskId == null) {
            return false;
        }

        int maxRetryCount = Math.max(1, workerProperties.getClaimRetryCount());
        long retryIntervalMs = Math.max(1L, workerProperties.getClaimRetryIntervalMs());

        for (int attempt = 1; attempt <= maxRetryCount; attempt++) {
            try {
                if (claimTask(taskId)) {
                    if (attempt > 1) {
                        log.info("Worker claimed task {} on retry attempt {}/{}", taskId, attempt, maxRetryCount);
                    }
                    return true;
                }
            } catch (Exception ex) {
                log.warn("Worker claim task {} failed on attempt {}/{}, continue retry check", taskId, attempt, maxRetryCount, ex);
            }

            AgentTaskEntity latestTask = agentTaskMapper.selectById(taskId);
            if (latestTask == null) {
                log.info("Worker claim retry stop for task {} because task does not exist", taskId);
                return false;
            }

            TaskStatus latestStatus;
            try {
                latestStatus = TaskStatus.fromValue(latestTask.getStatus());
            } catch (Exception ex) {
                log.warn("Worker claim retry stop for task {} because task status is invalid: {}", taskId, latestTask.getStatus());
                return false;
            }

            if (latestStatus != TaskStatus.WAITING_DISPATCH && latestStatus != TaskStatus.QUEUED) {
                log.info("Worker claim retry stop for task {} because status is {}", taskId, latestStatus);
                return false;
            }

            if (attempt >= maxRetryCount) {
                log.info("Worker claim retry exhausted for task {}, final status {}", taskId, latestStatus);
                return false;
            }

            log.debug("Worker claim retry for task {}, attempt {}/{}, current status {}, sleep {}ms",
                    taskId, attempt, maxRetryCount, latestStatus, retryIntervalMs);
            try {
                Thread.sleep(retryIntervalMs);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                log.warn("Worker claim retry interrupted for task {}", taskId);
                return false;
            }
        }
        return false;
    }

    @Override
    public void executeClaimedTask(Long taskId) {
        if (taskId == null) {
            return;
        }

        AgentTaskEntity task = agentTaskMapper.selectById(taskId);
        if (task == null) {
            log.warn("Skip execute claimed task because task {} does not exist", taskId);
            return;
        }

        TaskStatus taskStatus = TaskStatus.fromValue(task.getStatus());
        if (taskStatus != TaskStatus.RUNNING) {
            log.info("Skip execute claimed task {}, status={}", taskId, taskStatus);
            return;
        }

        String currentWorkerId = workerProperties.getWorkerId();
        if (!StringUtils.hasText(task.getWorkerId()) || !currentWorkerId.equals(task.getWorkerId())) {
            log.info("Skip execute claimed task {}, worker mismatch, owner={}, current={}", taskId, task.getWorkerId(), currentWorkerId);
            return;
        }

        if (!agentExecutionProperties.isEnabled()) {
            appendTaskLogSafely(
                    taskId,
                    TaskLogLevel.INFO.name(),
                    TaskLogEventType.AGENT_DISABLED.name(),
                    "Agent execution is disabled, keeping task in RUNNING",
                    currentWorkerId
            );
            return;
        }

        AgentRunResult result;
        try {
            AgentRunRequest request = buildRunRequest(task, currentWorkerId);
            AgentRunner runner = agentRunnerFactory.getRunner(request.getAgentType());
            result = runner.run(request);
        } catch (Exception ex) {
            log.error("Execute claimed task failed unexpectedly, taskId={}", taskId, ex);
            result = AgentRunResult.failed(-1, "RUNNER_EXCEPTION", "agent execution exception: " + ex.getMessage(), 0L);
        }

        appendRunnerOutputSafely(taskId, currentWorkerId, result);

        if (result.isTimeout()) {
            boolean updated = markTimeoutIfRunning(taskId, currentWorkerId, result.getErrorMessage());
            if (!updated) {
                log.warn("Mark task {} timeout skipped because running ownership changed", taskId);
            }
            return;
        }

        if (result.isSuccess()) {
            boolean updated = markSuccessIfRunning(taskId, currentWorkerId);
            if (!updated) {
                log.warn("Mark task {} success skipped because running ownership changed", taskId);
            }
            return;
        }

        boolean updated = markFailedIfRunning(taskId, currentWorkerId, result.getErrorMessage());
        if (!updated) {
            log.warn("Mark task {} failed skipped because running ownership changed", taskId);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void heartbeatCurrentWorkerTasks() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime leaseUntil = now.plusSeconds(Math.max(1, workerProperties.getLeaseSeconds()));
        int updated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("status", TaskStatus.RUNNING.name())
                .eq("worker_id", workerProperties.getWorkerId())
                .gt("lease_until", now)
                .set("heartbeat_at", now)
                .set("lease_until", leaseUntil)
                .setSql("version = version + 1"));
        if (updated > 0) {
            log.debug("Worker {} heartbeat renewed {} running tasks", workerProperties.getWorkerId(), updated);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int recoverExpiredRunningTasks() {
        LocalDateTime now = LocalDateTime.now();
        List<AgentTaskEntity> expiredTasks = agentTaskMapper.selectList(new LambdaQueryWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getStatus, TaskStatus.RUNNING.name())
                .isNotNull(AgentTaskEntity::getLeaseUntil)
                .lt(AgentTaskEntity::getLeaseUntil, now)
                .orderByAsc(AgentTaskEntity::getLeaseUntil)
                .last("LIMIT " + EXPIRED_SCAN_LIMIT));
        if (expiredTasks.isEmpty()) {
            return 0;
        }

        int recovered = 0;
        for (AgentTaskEntity task : expiredTasks) {
            int attemptCount = task.getAttemptCount() == null ? 0 : task.getAttemptCount();
            int maxAttempt = normalizeMaxAttemptCount(task);
            if (attemptCount >= maxAttempt) {
                if (markDeadIfExpired(task.getId(), task.getUserId(), now, task.getWorkerId())) {
                    recovered++;
                }
            } else {
                if (retryIfExpired(task.getId(), task.getUserId(), now, task.getWorkerId())) {
                    recovered++;
                }
            }
        }
        return recovered;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean markSuccessIfRunning(Long taskId, String workerId) {
        taskStatusMachine.checkTransit(TaskStatus.RUNNING, TaskStatus.SUCCEEDED);
        LocalDateTime now = LocalDateTime.now();
        int updated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("status", TaskStatus.RUNNING.name())
                .eq("worker_id", workerId)
                .set("status", TaskStatus.SUCCEEDED.name())
                .set("finished_at", now)
                .set("error_message", null)
                .set("last_error", null)
                .set("lease_until", null)
                .set("heartbeat_at", null)
                .setSql("version = version + 1"));
        if (updated == 1) {
            appendTaskLogSafely(
                    taskId,
                    TaskLogLevel.INFO.name(),
                    TaskLogEventType.TASK_SUCCESS.name(),
                    "Task finished successfully",
                    workerId
            );
            AgentTaskEntity task = agentTaskMapper.selectById(taskId);
            recordTaskEventSafely(taskId, task == null ? null : task.getUserId(), TaskEvent.SUCCEED,
                    TaskStatus.RUNNING, TaskStatus.SUCCEEDED, workerId, "Task finished successfully");
            generateTaskReportSafely(taskId);
        }
        return updated == 1;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean markFailedIfRunning(Long taskId, String workerId, String errorMessage) {
        taskStatusMachine.checkTransit(TaskStatus.RUNNING, TaskStatus.FAILED);
        LocalDateTime now = LocalDateTime.now();
        String normalizedError = normalizeTaskError(errorMessage, "Python agent execution failed");
        int updated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("status", TaskStatus.RUNNING.name())
                .eq("worker_id", workerId)
                .set("status", TaskStatus.FAILED.name())
                .set("finished_at", now)
                .set("error_message", normalizedError)
                .set("last_error", normalizedError)
                .set("lease_until", null)
                .set("heartbeat_at", null)
                .setSql("version = version + 1"));
        if (updated == 1) {
            appendTaskLogSafely(
                    taskId,
                    TaskLogLevel.ERROR.name(),
                    TaskLogEventType.TASK_FAILED.name(),
                    normalizedError,
                    workerId
            );
            AgentTaskEntity task = agentTaskMapper.selectById(taskId);
            recordTaskEventSafely(taskId, task == null ? null : task.getUserId(), TaskEvent.FAIL,
                    TaskStatus.RUNNING, TaskStatus.FAILED, workerId, normalizedError);
            generateTaskReportSafely(taskId);
        }
        return updated == 1;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean markTimeoutIfRunning(Long taskId, String workerId, String errorMessage) {
        taskStatusMachine.checkTransit(TaskStatus.RUNNING, TaskStatus.TIMEOUT);
        LocalDateTime now = LocalDateTime.now();
        String normalizedError = normalizeTaskError(errorMessage, "Python agent execution timeout");
        int updated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("status", TaskStatus.RUNNING.name())
                .eq("worker_id", workerId)
                .set("status", TaskStatus.TIMEOUT.name())
                .set("finished_at", now)
                .set("error_message", normalizedError)
                .set("last_error", normalizedError)
                .set("lease_until", null)
                .set("heartbeat_at", null)
                .setSql("version = version + 1"));
        if (updated == 1) {
            appendTaskLogSafely(
                    taskId,
                    TaskLogLevel.ERROR.name(),
                    TaskLogEventType.TASK_TIMEOUT.name(),
                    normalizedError,
                    workerId
            );
            AgentTaskEntity task = agentTaskMapper.selectById(taskId);
            recordTaskEventSafely(taskId, task == null ? null : task.getUserId(), TaskEvent.TIMEOUT,
                    TaskStatus.RUNNING, TaskStatus.TIMEOUT, workerId, normalizedError);
            generateTaskReportSafely(taskId);
        }
        return updated == 1;
    }

    @Override
    public AgentTaskEntity getTaskForWorker(Long taskId) {
        if (taskId == null) {
            return null;
        }
        return agentTaskMapper.selectById(taskId);
    }

    private AgentRunRequest buildRunRequest(AgentTaskEntity task, String workerId) {
        AgentRunRequest request = new AgentRunRequest();
        request.setTaskId(task.getId());
        request.setUserId(task.getUserId());
        request.setRequestId(task.getRequestId());
        request.setRepoUrl(task.getRepoUrl());
        request.setBranchName(task.getBranchName());
        request.setTaskType(task.getTaskType());
        request.setWorkerId(workerId);
        request.setAgentType(AgentType.fromMode(agentExecutionProperties.getMode()));
        return request;
    }

    private boolean markDeadIfExpired(Long taskId, Long userId, LocalDateTime now, String workerId) {
        taskStatusMachine.checkTransit(TaskStatus.RUNNING, TaskStatus.DEAD);
        int updated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("status", TaskStatus.RUNNING.name())
                .lt("lease_until", now)
                .set("status", TaskStatus.DEAD.name())
                .set("finished_at", now)
                .set("error_message", "worker lease expired and max attempts reached")
                .set("last_error", "worker lease expired and max attempts reached")
                .set("worker_id", null)
                .set("lease_until", null)
                .set("heartbeat_at", null)
                .setSql("version = version + 1"));
        if (updated == 1) {
            appendTaskLogSafely(
                    taskId,
                    TaskLogLevel.ERROR.name(),
                    TaskLogEventType.LEASE_EXPIRED_TIMEOUT.name(),
                    "Worker lease expired and max attempts reached",
                    workerId
            );
            recordTaskEventSafely(taskId, userId, TaskEvent.MARK_DEAD,
                    TaskStatus.RUNNING, TaskStatus.DEAD, workerId,
                    "Worker lease expired and max attempts reached");
            generateTaskReportSafely(taskId);
        }
        return updated == 1;
    }

    private boolean retryIfExpired(Long taskId, Long userId, LocalDateTime now, String workerId) {
        taskStatusMachine.checkTransit(TaskStatus.RUNNING, TaskStatus.RETRYING);
        int retryingUpdated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("status", TaskStatus.RUNNING.name())
                .lt("lease_until", now)
                .set("status", TaskStatus.RETRYING.name())
                .set("error_message", "worker lease expired, requeued")
                .set("last_error", "worker lease expired, requeued")
                .set("worker_id", null)
                .set("lease_until", null)
                .set("heartbeat_at", null)
                .setSql("version = version + 1"));
        if (retryingUpdated != 1) {
            return false;
        }

        recordTaskEventSafely(taskId, userId, TaskEvent.RETRY,
                TaskStatus.RUNNING, TaskStatus.RETRYING, workerId,
                "Worker lease expired, task retrying");
        taskStatusMachine.checkTransit(TaskStatus.RETRYING, TaskStatus.QUEUED);
        int queuedUpdated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("status", TaskStatus.RETRYING.name())
                .set("status", TaskStatus.QUEUED.name())
                .setSql("version = version + 1"));
        if (queuedUpdated == 1) {
            appendTaskLogSafely(
                    taskId,
                    TaskLogLevel.WARN.name(),
                    TaskLogEventType.LEASE_EXPIRED_REQUEUED.name(),
                    "Worker lease expired, task requeued",
                    workerId
            );
            recordTaskEventSafely(taskId, userId, TaskEvent.REQUEUE,
                    TaskStatus.RETRYING, TaskStatus.QUEUED, workerId,
                    "Worker lease expired, task requeued");
        }
        return queuedUpdated == 1;
    }

    private int normalizeMaxAttemptCount(AgentTaskEntity task) {
        if (task != null && task.getMaxAttempts() != null && task.getMaxAttempts() > 0) {
            return task.getMaxAttempts();
        }
        return Math.max(1, workerProperties.getMaxAttemptCount());
    }

    private String normalizeTaskError(String errorMessage, String defaultMessage) {
        String normalized = StringUtils.hasText(errorMessage) ? errorMessage.trim() : defaultMessage;
        return normalized.length() <= MAX_TASK_ERROR_LENGTH
                ? normalized
                : normalized.substring(0, MAX_TASK_ERROR_LENGTH);
    }

    private void appendRunnerOutputSafely(Long taskId, String workerId, AgentRunResult result) {
        if (result == null) {
            return;
        }
        if (StringUtils.hasText(result.getStdout())) {
            appendTaskLogSafely(taskId, TaskLogLevel.INFO.name(), TaskLogEventType.AGENT_STDOUT.name(),
                    normalizeTaskError(result.getStdout(), ""), workerId);
        }
        if (StringUtils.hasText(result.getStderr())) {
            appendTaskLogSafely(taskId, TaskLogLevel.WARN.name(), TaskLogEventType.AGENT_STDERR.name(),
                    normalizeTaskError(result.getStderr(), ""), workerId);
        }
    }

    private void appendTaskLogSafely(Long taskId, String level, String eventType, String message, String workerId) {
        try {
            taskLogService.appendLog(taskId, level, eventType, message, workerId);
        } catch (Exception ex) {
            log.warn("Append worker task log failed, taskId={}, eventType={}", taskId, eventType, ex);
        }
    }

    private void recordTaskEventSafely(Long taskId,
                                       Long userId,
                                       TaskEvent event,
                                       TaskStatus fromStatus,
                                       TaskStatus toStatus,
                                       String workerId,
                                       String reason) {
        try {
            taskEventLogService.record(taskId, userId, event, fromStatus, toStatus, workerId, reason);
        } catch (Exception ex) {
            log.warn("Record worker task event failed, taskId={}, event={}", taskId, event, ex);
        }
    }

    private void generateTaskReportSafely(Long taskId) {
        try {
            taskReportService.generateReportForFinishedTask(taskId);
        } catch (Exception ex) {
            log.warn("Generate task report failed but main flow continues, taskId={}", taskId, ex);
        }
    }
}
