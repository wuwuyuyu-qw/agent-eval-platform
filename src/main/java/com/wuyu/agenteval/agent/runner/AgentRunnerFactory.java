package com.wuyu.agenteval.agent.runner;

import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class AgentRunnerFactory {

    private final List<AgentRunner> runners;

    public AgentRunner getRunner(AgentType type) {
        return runners.stream()
                .filter(runner -> runner.supports(type))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "no agent runner for type: " + type));
    }
}
