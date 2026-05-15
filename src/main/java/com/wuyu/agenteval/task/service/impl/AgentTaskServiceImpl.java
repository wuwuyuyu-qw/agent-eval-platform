package com.wuyu.agenteval.task.service.impl;

import com.wuyu.agenteval.task.service.AgentTaskService;
import com.wuyu.agenteval.task.vo.AgentTaskVO;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

@Service
public class AgentTaskServiceImpl implements AgentTaskService {

    @Override
    public List<AgentTaskVO> listTasks() {
        return Collections.emptyList();
    }
}
