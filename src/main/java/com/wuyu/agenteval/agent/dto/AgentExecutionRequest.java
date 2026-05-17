package com.wuyu.agenteval.agent.dto;

import lombok.Data;

@Data
public class AgentExecutionRequest {

    private Long taskId;

    private Long userId;

    private String requestId;

    private String repoUrl;

    private String branchName;

    private String taskType;

    private String workerId;
}
