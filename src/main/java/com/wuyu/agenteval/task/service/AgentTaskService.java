package com.wuyu.agenteval.task.service;

import com.wuyu.agenteval.common.result.PageVO;
import com.wuyu.agenteval.task.dto.CreateTaskDTO;
import com.wuyu.agenteval.task.entity.AgentTaskEntity;
import com.wuyu.agenteval.task.vo.AgentTaskVO;

public interface AgentTaskService {
    AgentTaskVO createTask(CreateTaskDTO createTaskDTO);

    AgentTaskVO getTaskDetail(Long taskId);

    PageVO<AgentTaskVO> listMyTasks(Integer pageNo, Integer pageSize, String status);

    AgentTaskVO cancelTask(Long taskId);

    AgentTaskEntity getTaskById(Long taskId);

    boolean markQueuedIfWaitingDispatch(Long taskId);
}
