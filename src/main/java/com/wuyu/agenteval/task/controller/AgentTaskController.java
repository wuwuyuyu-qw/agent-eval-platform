package com.wuyu.agenteval.task.controller;

import com.wuyu.agenteval.common.result.Result;
import com.wuyu.agenteval.task.service.AgentTaskService;
import com.wuyu.agenteval.task.vo.AgentTaskVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class AgentTaskController {

    private final AgentTaskService agentTaskService;

    @GetMapping
    public Result<List<AgentTaskVO>> listTasks() {
        return Result.success(agentTaskService.listTasks());
    }
}
