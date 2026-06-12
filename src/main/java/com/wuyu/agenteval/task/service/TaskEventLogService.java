package com.wuyu.agenteval.task.service;

import com.wuyu.agenteval.task.enums.TaskEvent;
import com.wuyu.agenteval.task.enums.TaskStatus;

public interface TaskEventLogService {

    void record(Long taskId,
                Long userId,
                TaskEvent event,
                TaskStatus fromStatus,
                TaskStatus toStatus,
                String workerId,
                String reason);
}
