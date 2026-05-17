package com.wuyu.agenteval.report.controller;

import com.wuyu.agenteval.common.ratelimit.annotation.RateLimit;
import com.wuyu.agenteval.common.ratelimit.annotation.RateLimitDimension;
import com.wuyu.agenteval.common.result.Result;
import com.wuyu.agenteval.report.dto.TaskMetricsQueryDTO;
import com.wuyu.agenteval.report.service.TaskReportService;
import com.wuyu.agenteval.report.vo.TaskMetricsVO;
import com.wuyu.agenteval.report.vo.TaskReportVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@Tag(name = "Task Report", description = "Task report and metrics APIs")
@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class TaskReportController {

    private final TaskReportService taskReportService;

    @Operation(summary = "Task report", description = "Returns current user's task report by task id.")
    @GetMapping("/{taskId}/report")
    @RateLimit(name = "task-report", limit = 120, windowSeconds = 60, dimension = RateLimitDimension.USER)
    public Result<TaskReportVO> getTaskReport(@PathVariable("taskId") Long taskId) {
        return Result.success(taskReportService.getTaskReport(taskId));
    }

    @Operation(summary = "Task metrics summary", description = "Returns current user's task metrics summary.")
    @GetMapping("/metrics/summary")
    @RateLimit(name = "task-metrics", limit = 60, windowSeconds = 60, dimension = RateLimitDimension.USER)
    public Result<TaskMetricsVO> getTaskMetricsSummary(
            @RequestParam(value = "from", required = false) @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime to) {
        TaskMetricsQueryDTO queryDTO = new TaskMetricsQueryDTO();
        queryDTO.setFrom(from);
        queryDTO.setTo(to);
        return Result.success(taskReportService.getCurrentUserMetrics(queryDTO));
    }
}
