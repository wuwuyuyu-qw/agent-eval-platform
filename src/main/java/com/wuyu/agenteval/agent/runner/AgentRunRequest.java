package com.wuyu.agenteval.agent.runner;

import lombok.Data;

@Data
public class AgentRunRequest {

    private Long taskId;

    private Long userId;

    private String requestId;

    private String repoUrl;

    private String branchName;

    private String taskType;

    private String workerId;

    private AgentType agentType;
}
