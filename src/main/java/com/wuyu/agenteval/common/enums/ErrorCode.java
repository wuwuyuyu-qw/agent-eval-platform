package com.wuyu.agenteval.common.enums;

import lombok.Getter;

@Getter
public enum ErrorCode {
    SUCCESS(0, "success"),
    BAD_REQUEST(400, "request parameter invalid"),
    UNAUTHORIZED(401, "unauthorized"),
    FORBIDDEN(403, "forbidden"),
    NOT_FOUND(404, "resource not found"),
    CONFLICT(409, "resource conflict"),
    VALIDATION_ERROR(422, "validation error"),
    INTERNAL_ERROR(500, "internal server error"),

    USER_ALREADY_EXISTS(40901, "username already exists"),
    LOGIN_FAILED(40101, "username or password is incorrect"),
    TOKEN_INVALID(40102, "token is invalid or expired"),

    TASK_NOT_FOUND(40401, "task not found"),
    TASK_STATUS_ILLEGAL(40902, "task status transition is illegal"),
    TASK_ACCESS_DENIED(40301, "task access denied"),
    DUPLICATE_REQUEST_HANDLED(40903, "duplicate request has been handled by returning existing task"),
    REPORT_NOT_READY(40910, "task report is not ready"),
    RATE_LIMIT_EXCEEDED(42900, "too many requests"),

    OUTBOX_MESSAGE_CREATE_FAILED(50001, "failed to create outbox message");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
