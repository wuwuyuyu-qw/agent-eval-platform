package com.wuyu.agenteval.agent.runner;

import com.wuyu.agenteval.agent.dto.AgentExecutionRequest;
import com.wuyu.agenteval.agent.dto.AgentExecutionResult;
import com.wuyu.agenteval.agent.service.AgentExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class LocalProcessAgentRunner implements AgentRunner {

    private final ObjectProvider<AgentExecutor> agentExecutorProvider;

    @Override
    public AgentRunResult run(AgentRunRequest request) {
        AgentExecutor agentExecutor = agentExecutorProvider.getIfAvailable();
        if (agentExecutor == null) {
            return AgentRunResult.failed(-1, "RUNNER_UNAVAILABLE", "local process agent executor is not available", 0L);
        }

        try {
            AgentExecutionResult result = agentExecutor.execute(toExecutionRequest(request));
            return fromExecutionResult(result);
        } catch (Exception ex) {
            log.error("Local process agent runner failed, taskId={}", request == null ? null : request.getTaskId(), ex);
            return AgentRunResult.failed(-1, "RUNNER_EXCEPTION", "agent runner exception: " + ex.getMessage(), 0L);
        }
    }

    @Override
    public boolean supports(AgentType type) {
        return type == AgentType.LOCAL_PROCESS || type == AgentType.DOCKER;
    }

    private AgentExecutionRequest toExecutionRequest(AgentRunRequest request) {
        AgentExecutionRequest executionRequest = new AgentExecutionRequest();
        if (request == null) {
            return executionRequest;
        }
        executionRequest.setTaskId(request.getTaskId());
        executionRequest.setUserId(request.getUserId());
        executionRequest.setRequestId(request.getRequestId());
        executionRequest.setRepoUrl(request.getRepoUrl());
        executionRequest.setBranchName(request.getBranchName());
        executionRequest.setTaskType(request.getTaskType());
        executionRequest.setWorkerId(request.getWorkerId());
        return executionRequest;
    }

    private AgentRunResult fromExecutionResult(AgentExecutionResult result) {
        if (result == null) {
            return AgentRunResult.failed(-1, "EMPTY_RESULT", "agent executor returned empty result", 0L);
        }
        if (result.isTimeout()) {
            return AgentRunResult.timeout(result.getErrorMessage(), result.getDurationMs());
        }
        if (result.isSuccess()) {
            AgentRunResult runResult = AgentRunResult.success(
                    result.getExitCode(),
                    result.getStdout(),
                    result.getReportPath(),
                    result.getDurationMs()
            );
            runResult.setStderr(result.getStderr());
            return runResult;
        }
        AgentRunResult failed = AgentRunResult.failed(
                result.getExitCode(),
                result.getFailureType(),
                result.getErrorMessage(),
                result.getDurationMs()
        );
        failed.setStdout(result.getStdout());
        failed.setStderr(result.getStderr());
        failed.setReportPath(result.getReportPath());
        return failed;
    }
}
