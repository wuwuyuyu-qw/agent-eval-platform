package com.wuyu.agenteval.task.enums;

import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;

import java.util.Locale;

public enum TaskStatus {
    CREATED,
    DISPATCHING,
    WAITING_DISPATCH,
    QUEUED,
    RUNNING,
    AGENT_FIXING,
    RETESTING,
    SUCCEEDED,
    SUCCESS,
    FAILED,
    RETRYING,
    TIMEOUT,
    CANCELING,
    CANCELED,
    CANCELLED,
    DEAD;

    public static TaskStatus fromValue(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "task status is blank");
        }
        try {
            return TaskStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "invalid task status: " + value);
        }
    }

    public boolean isFinished() {
        return this == SUCCEEDED
                || this == SUCCESS
                || this == FAILED
                || this == TIMEOUT
                || this == CANCELED
                || this == CANCELLED
                || this == DEAD;
    }

    public TaskStatus canonical() {
        return switch (this) {
            case WAITING_DISPATCH -> DISPATCHING;
            case SUCCESS -> SUCCEEDED;
            case CANCELLED -> CANCELED;
            default -> this;
        };
    }
}
