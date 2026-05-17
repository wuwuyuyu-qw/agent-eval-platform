package com.wuyu.agenteval.report.vo;

import lombok.Data;

@Data
public class TaskMetricsVO {

    private Long totalTasks;

    private Long waitingDispatchCount;

    private Long queuedCount;

    private Long runningCount;

    private Long successCount;

    private Long failedCount;

    private Long timeoutCount;

    private Long cancelledCount;

    private Double successRate;

    private Long avgDurationMs;

    private Long maxDurationMs;

    private Long minDurationMs;

    private Long totalLogCount;

    private Long errorLogCount;

    private Long warnLogCount;
}
