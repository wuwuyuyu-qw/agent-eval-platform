package com.wuyu.agenteval.agent.runner;

import org.springframework.stereotype.Component;

@Component
public class MockAgentRunner implements AgentRunner {

    @Override
    public AgentRunResult run(AgentRunRequest request) {
        Long taskId = request == null ? null : request.getTaskId();
        return AgentRunResult.success(0, "mock agent completed task " + taskId, null, 1L);
    }

    @Override
    public boolean supports(AgentType type) {
        return type == AgentType.MOCK;
    }
}
