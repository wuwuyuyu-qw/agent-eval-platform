package com.wuyu.agenteval.task.controller;

import com.wuyu.agenteval.common.ratelimit.annotation.RateLimit;
import com.wuyu.agenteval.common.ratelimit.annotation.RateLimitDimension;
import com.wuyu.agenteval.common.result.PageVO;
import com.wuyu.agenteval.common.result.Result;
import com.wuyu.agenteval.task.dto.CreateTaskDTO;
import com.wuyu.agenteval.task.service.AgentTaskService;
import com.wuyu.agenteval.task.vo.AgentTaskVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Task APIs.
 */
@Tag(name = "Task", description = "Agent task APIs")
@Validated
@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class AgentTaskController {

    private final AgentTaskService agentTaskService;

    @Operation(summary = "Create task", description = "Creates task with requestId idempotency under current user.")
    @PostMapping
    @RateLimit(name = "create-task", limit = 10, windowSeconds = 60, dimension = RateLimitDimension.USER_OR_IP)
    public Result<AgentTaskVO> createTask(@Valid @RequestBody CreateTaskDTO createTaskDTO) {
        return Result.success(agentTaskService.createTask(createTaskDTO));
    }

    @Operation(summary = "Task detail", description = "Returns one task of current user.")
    @GetMapping("/{id}")
    public Result<AgentTaskVO> getTaskDetail(@PathVariable("id") Long id) {
        return Result.success(agentTaskService.getTaskDetail(id));
    }

    @Operation(summary = "Task list", description = "Returns paged tasks of current user.")
    @GetMapping
    @RateLimit(name = "list-task", limit = 120, windowSeconds = 60, dimension = RateLimitDimension.USER)
    public Result<PageVO<AgentTaskVO>> listTasks(
            @RequestParam(defaultValue = "1") @Min(1) Integer pageNo,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) Integer pageSize,
            @RequestParam(required = false) String status) {
        return Result.success(agentTaskService.listMyTasks(pageNo, pageSize, status));
    }

    @Operation(summary = "Cancel task", description = "Cancels task when current status is WAITING_DISPATCH or QUEUED.")
    @PostMapping("/{id}/cancel")
    public Result<AgentTaskVO> cancelTask(@PathVariable("id") Long id) {
        return Result.success(agentTaskService.cancelTask(id));
    }
}
