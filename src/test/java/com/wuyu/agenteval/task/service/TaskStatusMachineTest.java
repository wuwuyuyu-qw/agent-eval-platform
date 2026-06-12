package com.wuyu.agenteval.task.service;

import com.wuyu.agenteval.common.exception.BusinessException;
import com.wuyu.agenteval.task.enums.TaskStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TaskStatusMachineTest {

    private final TaskStatusMachine taskStatusMachine = new TaskStatusMachine();

    @Test
    void shouldAllowCoreLifecycleTransitions() {
        assertThat(taskStatusMachine.canTransit(TaskStatus.CREATED, TaskStatus.DISPATCHING)).isTrue();
        assertThat(taskStatusMachine.canTransit(TaskStatus.WAITING_DISPATCH, TaskStatus.QUEUED)).isTrue();
        assertThat(taskStatusMachine.canTransit(TaskStatus.QUEUED, TaskStatus.RUNNING)).isTrue();
        assertThat(taskStatusMachine.canTransit(TaskStatus.RUNNING, TaskStatus.SUCCEEDED)).isTrue();
        assertThat(taskStatusMachine.canTransit(TaskStatus.RUNNING, TaskStatus.FAILED)).isTrue();
        assertThat(taskStatusMachine.canTransit(TaskStatus.RUNNING, TaskStatus.TIMEOUT)).isTrue();
        assertThat(taskStatusMachine.canTransit(TaskStatus.FAILED, TaskStatus.RETRYING)).isTrue();
        assertThat(taskStatusMachine.canTransit(TaskStatus.RETRYING, TaskStatus.QUEUED)).isTrue();
        assertThat(taskStatusMachine.canTransit(TaskStatus.RUNNING, TaskStatus.CANCELING)).isTrue();
        assertThat(taskStatusMachine.canTransit(TaskStatus.CANCELING, TaskStatus.CANCELED)).isTrue();
    }

    @Test
    void shouldRejectIllegalTransition() {
        assertThatThrownBy(() -> taskStatusMachine.checkTransit(TaskStatus.SUCCEEDED, TaskStatus.RUNNING))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cannot transit");
    }
}
