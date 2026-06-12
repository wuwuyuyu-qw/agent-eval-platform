package com.wuyu.agenteval.agent.runner;

import lombok.Data;
import org.springframework.util.StringUtils;

@Data
public class AgentRunResult {

    private boolean success;

    private boolean timeout;

    private int exitCode;

    private String stdout;

    private String stderr;

    private String reportPath;

    private long durationMs;

    private String failureType;

    private String errorMessage;

    public static AgentRunResult success(int exitCode, String stdout, String reportPath, long durationMs) {
        AgentRunResult result = new AgentRunResult();
        result.setSuccess(true);
        result.setExitCode(exitCode);
        result.setStdout(stdout);
        result.setReportPath(reportPath);
        result.setDurationMs(durationMs);
        return result;
    }

    public static AgentRunResult failed(int exitCode, String failureType, String errorMessage, long durationMs) {
        AgentRunResult result = new AgentRunResult();
        result.setSuccess(false);
        result.setTimeout(false);
        result.setExitCode(exitCode);
        result.setFailureType(StringUtils.hasText(failureType) ? failureType : "FAILED");
        result.setErrorMessage(errorMessage);
        result.setStderr(errorMessage);
        result.setDurationMs(durationMs);
        return result;
    }

    public static AgentRunResult timeout(String errorMessage, long durationMs) {
        AgentRunResult result = failed(-1, "TIMEOUT", errorMessage, durationMs);
        result.setTimeout(true);
        return result;
    }
}
