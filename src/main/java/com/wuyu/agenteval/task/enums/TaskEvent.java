package com.wuyu.agenteval.task.enums;

public enum TaskEvent {
    CREATE,
    ENQUEUE,
    START_DISPATCH,
    CLAIM,
    HEARTBEAT,
    SUCCEED,
    FAIL,
    TIMEOUT,
    RETRY,
    REQUEUE,
    CANCEL_REQUEST,
    CANCEL,
    MARK_DEAD
}
