package com.wuyu.agenteval.task.enums;

import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;

import java.util.Locale;

public enum TaskStatus {
    CREATED,
    WAITING_DISPATCH,
    QUEUED,
    RUNNING,
    AGENT_FIXING,
    RETESTING,
    SUCCESS,
    FAILED,
    TIMEOUT,
    CANCELLED;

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
}
