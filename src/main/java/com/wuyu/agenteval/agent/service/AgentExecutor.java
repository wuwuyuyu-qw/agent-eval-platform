package com.wuyu.agenteval.agent.service;

import com.wuyu.agenteval.agent.dto.AgentExecutionRequest;
import com.wuyu.agenteval.agent.dto.AgentExecutionResult;

public interface AgentExecutor {

    AgentExecutionResult execute(AgentExecutionRequest request);
}
