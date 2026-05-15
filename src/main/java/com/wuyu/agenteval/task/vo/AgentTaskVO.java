package com.wuyu.agenteval.task.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AgentTaskVO {
    private Long id;
    private Long userId;
    private String requestId;
    private String repoUrl;
    private String branchName;
    private String taskType;
    private String status;
    private String errorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}
