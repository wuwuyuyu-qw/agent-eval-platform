package com.wuyu.agenteval.agent.runner;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRunnerTest {

    @Test
    void factoryShouldSelectMockRunner() {
        MockAgentRunner mockAgentRunner = new MockAgentRunner();
        AgentRunnerFactory factory = new AgentRunnerFactory(List.of(mockAgentRunner, new HttpAgentRunner()));

        AgentRunner runner = factory.getRunner(AgentType.MOCK);

        assertThat(runner).isSameAs(mockAgentRunner);
    }

    @Test
    void mockRunnerShouldSucceed() {
        MockAgentRunner runner = new MockAgentRunner();
        AgentRunRequest request = new AgentRunRequest();
        request.setTaskId(100L);
        request.setAgentType(AgentType.MOCK);

        AgentRunResult result = runner.run(request);

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getExitCode()).isZero();
        assertThat(result.getStdout()).contains("100");
    }
}
