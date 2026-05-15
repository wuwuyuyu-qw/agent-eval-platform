package com.wuyu.agenteval.task.enums;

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
    CANCELLED
}
