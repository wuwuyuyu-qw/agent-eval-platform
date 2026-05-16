package com.wuyu.agenteval.outbox.service;

import com.wuyu.agenteval.outbox.entity.OutboxMessageEntity;
import com.wuyu.agenteval.task.entity.AgentTaskEntity;

import java.time.LocalDateTime;
import java.util.List;

public interface OutboxMessageService {

    void createTaskCreatedMessage(AgentTaskEntity task);

    List<OutboxMessageEntity> listDispatchablePendingMessages(LocalDateTime now, int limit);

    void markAsSent(Long outboxId);

    void markAsFailedOrPendingRetry(Long outboxId, String errorMessage);

    void markAsSkipped(Long outboxId, String reason);
}
