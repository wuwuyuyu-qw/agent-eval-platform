package com.wuyu.agenteval.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Data
@Component
@ConfigurationProperties(prefix = "agent.execution")
public class AgentExecutionProperties {

    private boolean enabled = false;

    private String mode = "local-process";

    private String pythonPath = "python";

    private String agentHome = "S:/coding_agent";

    private String workingDir = "S:/coding_agent";

    private String commandTemplate = "{python} {agentHome}/main.py";

    private long timeoutSeconds = 300L;

    private int maxLogLineLength = 2000;

    private boolean logStdout = true;

    private boolean logStderr = true;

    private boolean semanticResultEnabled = true;

    private String taskWorkspaceRoot = "S:/agent-eval-platform/runtime/tasks";

    private boolean cleanupWorkspace = false;

    private List<String> envAllowList = new ArrayList<>();
}
