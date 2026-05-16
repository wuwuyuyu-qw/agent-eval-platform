package com.wuyu.agenteval.worker.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.wuyu.agenteval.task.entity.AgentTaskEntity;
import com.wuyu.agenteval.task.enums.TaskStatus;
import com.wuyu.agenteval.task.mapper.AgentTaskMapper;
import com.wuyu.agenteval.task.service.TaskStatusMachine;
import com.wuyu.agenteval.worker.config.WorkerProperties;
import com.wuyu.agenteval.worker.service.TaskWorkerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class TaskWorkerServiceImpl implements TaskWorkerService {

    private static final int EXPIRED_SCAN_LIMIT = 100;

    private final AgentTaskMapper agentTaskMapper;
    private final TaskStatusMachine taskStatusMachine;
    private final WorkerProperties workerProperties;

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
        int maxAttempt = normalizeMaxAttemptCount();
        LocalDateTime now = LocalDateTime.now();
        if (currentAttempt >= maxAttempt) {
            taskStatusMachine.checkTransit(TaskStatus.QUEUED, TaskStatus.TIMEOUT);
            int timeoutUpdated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                    .eq("id", taskId)
                    .eq("status", TaskStatus.QUEUED.name())
                    .set("status", TaskStatus.TIMEOUT.name())
                    .set("finished_at", now)
                    .set("error_message", "max attempt reached before claim")
                    .set("worker_id", null)
                    .set("lease_until", null)
                    .set("heartbeat_at", null)
                    .setSql("version = version + 1"));
            if (timeoutUpdated == 1) {
                log.warn("Task {} moved to TIMEOUT before claim because attempt_count >= max_attempt_count", taskId);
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
                .setSql("started_at = IFNULL(started_at, NOW())")
                .setSql("attempt_count = attempt_count + 1")
                .setSql("version = version + 1"));
        return updated == 1;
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
        int maxAttempt = normalizeMaxAttemptCount();
        for (AgentTaskEntity task : expiredTasks) {
            int attemptCount = task.getAttemptCount() == null ? 0 : task.getAttemptCount();
            if (attemptCount >= maxAttempt) {
                if (markTimeoutIfExpired(task.getId(), now)) {
                    recovered++;
                }
            } else {
                if (requeueIfExpired(task.getId(), now)) {
                    recovered++;
                }
            }
        }
        return recovered;
    }

    @Override
    public AgentTaskEntity getTaskForWorker(Long taskId) {
        if (taskId == null) {
            return null;
        }
        return agentTaskMapper.selectById(taskId);
    }

    private boolean markTimeoutIfExpired(Long taskId, LocalDateTime now) {
        taskStatusMachine.checkTransit(TaskStatus.RUNNING, TaskStatus.TIMEOUT);
        int updated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("status", TaskStatus.RUNNING.name())
                .lt("lease_until", now)
                .set("status", TaskStatus.TIMEOUT.name())
                .set("finished_at", now)
                .set("error_message", "worker lease expired and max attempts reached")
                .set("worker_id", null)
                .set("lease_until", null)
                .set("heartbeat_at", null)
                .setSql("version = version + 1"));
        return updated == 1;
    }

    private boolean requeueIfExpired(Long taskId, LocalDateTime now) {
        taskStatusMachine.checkTransit(TaskStatus.RUNNING, TaskStatus.QUEUED);
        int updated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("status", TaskStatus.RUNNING.name())
                .lt("lease_until", now)
                .set("status", TaskStatus.QUEUED.name())
                .set("error_message", "worker lease expired, requeued")
                .set("worker_id", null)
                .set("lease_until", null)
                .set("heartbeat_at", null)
                .setSql("version = version + 1"));
        return updated == 1;
    }

    private int normalizeMaxAttemptCount() {
        return Math.max(1, workerProperties.getMaxAttemptCount());
    }
}
