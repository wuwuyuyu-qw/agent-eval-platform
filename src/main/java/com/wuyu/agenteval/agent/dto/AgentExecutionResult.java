package com.wuyu.agenteval.agent.dto;

import lombok.Data;

@Data
public class AgentExecutionResult {

    private boolean success;

    private boolean timeout;

    private int exitCode;

    private String errorMessage;

    private String stdout;

    private String stderr;

    private String reportPath;

    private String failureType;

    private long durationMs;

    public static AgentExecutionResult success(int exitCode, long durationMs) {
        AgentExecutionResult result = new AgentExecutionResult();
        result.setSuccess(true);
        result.setTimeout(false);
        result.setExitCode(exitCode);
        result.setDurationMs(durationMs);
        return result;
    }

    public static AgentExecutionResult failed(int exitCode, String errorMessage, long durationMs) {
        AgentExecutionResult result = new AgentExecutionResult();
        result.setSuccess(false);
        result.setTimeout(false);
        result.setExitCode(exitCode);
        result.setErrorMessage(errorMessage);
        result.setDurationMs(durationMs);
        return result;
    }

    public static AgentExecutionResult timeout(String errorMessage, long durationMs) {
        AgentExecutionResult result = new AgentExecutionResult();
        result.setSuccess(false);
        result.setTimeout(true);
        result.setExitCode(-1);
        result.setErrorMessage(errorMessage);
        result.setDurationMs(durationMs);
        return result;
    }
}
