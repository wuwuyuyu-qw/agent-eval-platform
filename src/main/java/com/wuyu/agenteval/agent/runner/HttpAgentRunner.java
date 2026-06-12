package com.wuyu.agenteval.agent.runner;

import org.springframework.stereotype.Component;

@Component
public class HttpAgentRunner implements AgentRunner {

    @Override
    public AgentRunResult run(AgentRunRequest request) {
        return AgentRunResult.failed(-1, "UNIMPLEMENTED", "HTTP agent runner is not configured in this milestone", 0L);
    }

    @Override
    public boolean supports(AgentType type) {
        return type == AgentType.HTTP;
    }
}
