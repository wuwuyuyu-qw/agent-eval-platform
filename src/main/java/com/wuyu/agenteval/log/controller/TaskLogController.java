package com.wuyu.agenteval.log.controller;

import com.wuyu.agenteval.common.ratelimit.annotation.RateLimit;
import com.wuyu.agenteval.common.ratelimit.annotation.RateLimitDimension;
import com.wuyu.agenteval.common.result.Result;
import com.wuyu.agenteval.log.service.TaskLogService;
import com.wuyu.agenteval.log.vo.TaskLogVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@Tag(name = "Task Log", description = "Task log history and SSE streaming APIs")
@Validated
@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class TaskLogController {

    private final TaskLogService taskLogService;

    @Operation(summary = "Task logs", description = "Returns task logs of current user in ascending order.")
    @GetMapping("/{taskId}/logs")
    @RateLimit(name = "task-logs", limit = 120, windowSeconds = 60, dimension = RateLimitDimension.USER)
    public Result<List<TaskLogVO>> listTaskLogs(
            @PathVariable("taskId") Long taskId,
            @RequestParam(required = false) Long afterId,
            @RequestParam(required = false, defaultValue = "100") @Min(1) @Max(500) Integer limit) {
        return Result.success(taskLogService.listTaskLogsForCurrentUser(taskId, afterId, limit));
    }

    @Operation(summary = "Task log stream", description = "Subscribes task logs via SSE for current user.")
    @GetMapping("/{taskId}/logs/stream")
    @RateLimit(name = "task-log-stream", limit = 20, windowSeconds = 60, dimension = RateLimitDimension.USER)
    public SseEmitter streamTaskLogs(
            @PathVariable("taskId") Long taskId,
            @RequestParam(required = false) Long lastEventId) {
        return taskLogService.subscribeTaskLogs(taskId, lastEventId);
    }
}
