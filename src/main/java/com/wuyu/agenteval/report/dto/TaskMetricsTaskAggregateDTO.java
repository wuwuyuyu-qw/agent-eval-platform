package com.wuyu.agenteval.report.dto;

import lombok.Data;

@Data
public class TaskMetricsTaskAggregateDTO {

    private Long totalTasks;

    private Long waitingDispatchCount;

    private Long queuedCount;

    private Long runningCount;

    private Long successCount;

    private Long failedCount;

    private Long timeoutCount;

    private Long cancelledCount;

    private Long avgDurationMs;

    private Long maxDurationMs;

    private Long minDurationMs;
}
