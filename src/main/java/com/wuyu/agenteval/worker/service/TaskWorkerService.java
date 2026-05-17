package com.wuyu.agenteval.worker.service;

import com.wuyu.agenteval.task.entity.AgentTaskEntity;

public interface TaskWorkerService {

    boolean claimTask(Long taskId);

    boolean claimTaskWithRetry(Long taskId);

    void executeClaimedTask(Long taskId);

    void heartbeatCurrentWorkerTasks();

    int recoverExpiredRunningTasks();

    boolean markSuccessIfRunning(Long taskId, String workerId);

    boolean markFailedIfRunning(Long taskId, String workerId, String errorMessage);

    boolean markTimeoutIfRunning(Long taskId, String workerId, String errorMessage);

    AgentTaskEntity getTaskForWorker(Long taskId);
}
