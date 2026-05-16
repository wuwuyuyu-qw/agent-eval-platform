package com.wuyu.agenteval.outbox.dispatcher;

import com.wuyu.agenteval.mq.config.RabbitTaskProperties;
import com.wuyu.agenteval.outbox.config.OutboxDispatcherProperties;
import com.wuyu.agenteval.outbox.entity.OutboxMessageEntity;
import com.wuyu.agenteval.outbox.enums.OutboxEventType;
import com.wuyu.agenteval.outbox.service.OutboxMessageService;
import com.wuyu.agenteval.task.entity.AgentTaskEntity;
import com.wuyu.agenteval.task.enums.TaskStatus;
import com.wuyu.agenteval.task.service.AgentTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxDispatcher {

    private static final int DEFAULT_BATCH_SIZE = 20;

    private final OutboxMessageService outboxMessageService;
    private final AgentTaskService agentTaskService;
    private final RabbitTemplate rabbitTemplate;
    private final RabbitTaskProperties rabbitTaskProperties;
    private final OutboxDispatcherProperties outboxDispatcherProperties;

    public void dispatchPendingMessagesOnce() {
        int batchSize = normalizeBatchSize(outboxDispatcherProperties.getBatchSize());
        List<OutboxMessageEntity> pendingMessages = outboxMessageService
                .listDispatchablePendingMessages(LocalDateTime.now(), batchSize);
        if (pendingMessages.isEmpty()) {
            log.debug("No outbox pending messages to dispatch.");
            return;
        }

        for (OutboxMessageEntity message : pendingMessages) {
            try {
                dispatchOneMessage(message);
            } catch (AmqpException ex) {
                log.error("RabbitMQ dispatch failed, outboxId={}, messageId={}", message.getId(), message.getMessageId(), ex);
                outboxMessageService.markAsFailedOrPendingRetry(message.getId(), ex.getMessage());
            } catch (Exception ex) {
                log.error("Unexpected outbox dispatch error, outboxId={}, messageId={}", message.getId(), message.getMessageId(), ex);
                outboxMessageService.markAsFailedOrPendingRetry(message.getId(), ex.getMessage());
            }
        }
    }

    private void dispatchOneMessage(OutboxMessageEntity message) {
        if (!OutboxEventType.TASK_CREATED.name().equals(message.getEventType())) {
            outboxMessageService.markAsSkipped(message.getId(), "unsupported event type: " + message.getEventType());
            log.warn("Skip outbox {} due to unsupported event type {}", message.getId(), message.getEventType());
            return;
        }

        AgentTaskEntity taskEntity = agentTaskService.getTaskById(message.getAggregateId());
        if (taskEntity == null) {
            outboxMessageService.markAsSkipped(message.getId(), "task not found: " + message.getAggregateId());
            log.warn("Skip outbox {} because related task {} was not found", message.getId(), message.getAggregateId());
            return;
        }

        TaskStatus taskStatus = TaskStatus.fromValue(taskEntity.getStatus());
        if (taskStatus == TaskStatus.CANCELLED) {
            outboxMessageService.markAsSkipped(message.getId(), "task already cancelled");
            log.info("Skip outbox {} because task {} is cancelled", message.getId(), taskEntity.getId());
            return;
        }
        if (taskStatus != TaskStatus.WAITING_DISPATCH) {
            outboxMessageService.markAsSkipped(message.getId(), "task status is " + taskStatus + ", skip dispatch");
            log.warn("Skip outbox {} because task {} status is {}", message.getId(), taskEntity.getId(), taskStatus);
            return;
        }

        rabbitTemplate.convertAndSend(
                rabbitTaskProperties.getExchange(),
                rabbitTaskProperties.getRoutingKey(),
                message.getPayload(),
                mqMessage -> {
                    MessageProperties properties = mqMessage.getMessageProperties();
                    properties.setMessageId(message.getMessageId());
                    properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
                    properties.setHeader("eventType", message.getEventType());
                    properties.setHeader("aggregateType", message.getAggregateType());
                    properties.setHeader("aggregateId", message.getAggregateId());
                    return mqMessage;
                }
        );

        outboxMessageService.markAsSent(message.getId());
        boolean queued = agentTaskService.markQueuedIfWaitingDispatch(taskEntity.getId());
        if (!queued) {
            log.warn("Outbox {} sent but task {} was not updated to QUEUED", message.getId(), taskEntity.getId());
        } else {
            log.info("Outbox {} sent and task {} moved to QUEUED", message.getId(), taskEntity.getId());
        }
    }

    private int normalizeBatchSize(int batchSize) {
        return batchSize > 0 ? batchSize : DEFAULT_BATCH_SIZE;
    }
}
