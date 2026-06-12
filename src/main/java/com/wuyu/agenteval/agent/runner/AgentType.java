package com.wuyu.agenteval.agent.runner;

import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import org.springframework.util.StringUtils;

import java.util.Locale;

public enum AgentType {
    LOCAL_PROCESS,
    HTTP,
    MOCK,
    DOCKER;

    public static AgentType fromMode(String mode) {
        if (!StringUtils.hasText(mode)) {
            return LOCAL_PROCESS;
        }
        String normalized = mode.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        try {
            return AgentType.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "unsupported agent type: " + mode);
        }
    }
}
