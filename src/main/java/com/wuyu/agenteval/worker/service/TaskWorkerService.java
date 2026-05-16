package com.wuyu.agenteval.worker.service;

import com.wuyu.agenteval.task.entity.AgentTaskEntity;

public interface TaskWorkerService {

    boolean claimTask(Long taskId);

    void heartbeatCurrentWorkerTasks();

    int recoverExpiredRunningTasks();

    AgentTaskEntity getTaskForWorker(Long taskId);
}
