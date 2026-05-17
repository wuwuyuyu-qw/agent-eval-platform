package com.wuyu.agenteval.report.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TaskMetricsQueryDTO {

    private LocalDateTime from;

    private LocalDateTime to;
}
