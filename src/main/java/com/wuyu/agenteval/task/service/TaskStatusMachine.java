package com.wuyu.agenteval.task.service;

import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import com.wuyu.agenteval.task.enums.TaskStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Task status transition validator.
 */
@Component
public class TaskStatusMachine {

    private final Map<TaskStatus, Set<TaskStatus>> transitionMap = new EnumMap<>(TaskStatus.class);

    public TaskStatusMachine() {
        allow(TaskStatus.CREATED, TaskStatus.DISPATCHING);
        allow(TaskStatus.CREATED, TaskStatus.WAITING_DISPATCH);
        allow(TaskStatus.DISPATCHING, TaskStatus.QUEUED);
        allow(TaskStatus.DISPATCHING, TaskStatus.CANCELING);
        allow(TaskStatus.DISPATCHING, TaskStatus.CANCELED);
        allow(TaskStatus.WAITING_DISPATCH, TaskStatus.CANCELLED);
        allow(TaskStatus.WAITING_DISPATCH, TaskStatus.CANCELING);
        allow(TaskStatus.WAITING_DISPATCH, TaskStatus.CANCELED);
        allow(TaskStatus.QUEUED, TaskStatus.CANCELLED);
        allow(TaskStatus.QUEUED, TaskStatus.CANCELING);
        allow(TaskStatus.QUEUED, TaskStatus.CANCELED);
        allow(TaskStatus.QUEUED, TaskStatus.TIMEOUT);
        allow(TaskStatus.QUEUED, TaskStatus.DEAD);

        allow(TaskStatus.WAITING_DISPATCH, TaskStatus.QUEUED);
        allow(TaskStatus.QUEUED, TaskStatus.RUNNING);
        allow(TaskStatus.RUNNING, TaskStatus.RETRYING);
        allow(TaskStatus.RETRYING, TaskStatus.QUEUED);
        allow(TaskStatus.RUNNING, TaskStatus.AGENT_FIXING);
        allow(TaskStatus.AGENT_FIXING, TaskStatus.RETESTING);
        allow(TaskStatus.RETESTING, TaskStatus.SUCCESS);
        allow(TaskStatus.RETESTING, TaskStatus.SUCCEEDED);
        allow(TaskStatus.RUNNING, TaskStatus.SUCCESS);
        allow(TaskStatus.RUNNING, TaskStatus.SUCCEEDED);
        allow(TaskStatus.RUNNING, TaskStatus.FAILED);
        allow(TaskStatus.RUNNING, TaskStatus.TIMEOUT);
        allow(TaskStatus.RUNNING, TaskStatus.CANCELING);
        allow(TaskStatus.CANCELING, TaskStatus.CANCELED);
        allow(TaskStatus.CANCELING, TaskStatus.CANCELLED);
        allow(TaskStatus.RUNNING, TaskStatus.DEAD);
        allow(TaskStatus.FAILED, TaskStatus.RETRYING);
        allow(TaskStatus.TIMEOUT, TaskStatus.RETRYING);
        allow(TaskStatus.FAILED, TaskStatus.DEAD);
        allow(TaskStatus.TIMEOUT, TaskStatus.DEAD);
    }

    public boolean canTransit(TaskStatus from, TaskStatus to) {
        if (from == null || to == null) {
            return false;
        }
        Set<TaskStatus> toSet = transitionMap.get(from);
        return toSet != null && toSet.contains(to);
    }

    public void checkTransit(TaskStatus from, TaskStatus to) {
        if (!canTransit(from, to)) {
            throw new BusinessException(
                    ErrorCode.TASK_STATUS_ILLEGAL,
                    "task status cannot transit from " + from + " to " + to
            );
        }
    }

    private void allow(TaskStatus from, TaskStatus to) {
        transitionMap.computeIfAbsent(from, key -> EnumSet.noneOf(TaskStatus.class)).add(to);
    }
}
