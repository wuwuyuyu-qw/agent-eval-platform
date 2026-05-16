package com.wuyu.agenteval.log.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TaskLogVO {

    private Long id;

    private Long taskId;

    private Long userId;

    private String level;

    private String eventType;

    private String message;

    private String workerId;

    private LocalDateTime createdAt;
}
