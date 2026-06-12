package com.wuyu.agenteval.task.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("agent_task")
public class AgentTaskEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String requestId;

    private String repoUrl;

    private String branchName;

    private String taskType;

    private String status;

    private String errorMessage;

    private Integer version;

    private String workerId;

    private LocalDateTime leaseUntil;

    private LocalDateTime heartbeatAt;

    private Integer attemptCount;

    private Integer maxAttempts;

    private String lastError;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    @TableLogic
    private Integer deleted;
}
