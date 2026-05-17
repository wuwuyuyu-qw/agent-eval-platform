package com.wuyu.agenteval.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "agent.docker")
public class AgentDockerProperties {

    private String dockerPath = "docker";

    private String image = "python:3.11-slim";

    private String hostWorkspaceRoot = "S:/agent-eval-platform/runtime/tasks";

    private String containerWorkspace = "/workspace";

    private String containerTaskDir = "/task";

    private String containerAgentHome = "/agent";

    private boolean mountAgentHome = true;

    private String network = "none";

    private String memory = "512m";

    private String cpus = "1.0";

    private int pidsLimit = 256;

    private boolean removeContainer = true;

    private boolean cleanupWorkspace = true;

    private String containerNamePrefix = "agent-eval-task-";

    private String commandTemplate = "{python} /workspace/docs/scripts/fake_agent_success.py";
}
