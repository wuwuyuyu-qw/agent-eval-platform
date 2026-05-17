package com.wuyu.agenteval.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "agent.execution")
public class AgentExecutionProperties {

    private boolean enabled = false;

    private String mode = "local-process";

    private String pythonPath = "python";

    private String agentHome = "S:/coding_agent";

    private String workingDir = "S:/coding_agent";

    private String commandTemplate = "{python} -m coding_agent --repo {repoUrl} --branch {branchName} --task-type {taskType}";

    private long timeoutSeconds = 300L;

    private int maxLogLineLength = 2000;

    private boolean logStdout = true;

    private boolean logStderr = true;
}
