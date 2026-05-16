package com.wuyu.agenteval.worker.dto;

import lombok.Data;

@Data
public class TaskCreatedMessage {

    private Long taskId;

    private Long userId;

    private String requestId;

    private String repoUrl;

    private String branchName;

    private String taskType;
}
