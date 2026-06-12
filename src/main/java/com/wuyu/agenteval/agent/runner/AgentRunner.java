package com.wuyu.agenteval.agent.runner;

public interface AgentRunner {

    AgentRunResult run(AgentRunRequest request);

    boolean supports(AgentType type);
}
