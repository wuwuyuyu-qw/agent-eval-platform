package com.wuyu.agenteval.report.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("task_report")
public class TaskReportEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long taskId;

    private Long userId;

    private String requestId;

    private String taskStatus;

    private String summary;

    private String agentMode;

    private String workerId;

    private Long durationMs;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    private Integer totalLogCount;

    private Integer stdoutCount;

    private Integer stderrCount;

    private Integer errorCount;

    private Integer warnCount;

    private String lastErrorMessage;

    private String reportJson;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
