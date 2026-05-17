package com.wuyu.agenteval.report.dto;

import lombok.Data;

@Data
public class TaskMetricsLogAggregateDTO {

    private Long totalLogCount;

    private Long errorLogCount;

    private Long warnLogCount;
}
