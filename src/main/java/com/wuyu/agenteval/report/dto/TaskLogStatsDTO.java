package com.wuyu.agenteval.report.dto;

import lombok.Data;

@Data
public class TaskLogStatsDTO {

    private Long totalLogCount;

    private Long stdoutCount;

    private Long stderrCount;

    private Long errorCount;

    private Long warnCount;
}
