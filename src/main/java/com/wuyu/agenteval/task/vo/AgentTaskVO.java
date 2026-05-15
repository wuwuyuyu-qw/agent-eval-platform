package com.wuyu.agenteval.task.vo;

import lombok.Data;

@Data
public class AgentTaskVO {
    private Long id;
    private Long userId;
    private String requestId;
    private String taskType;
    private String status;
}
