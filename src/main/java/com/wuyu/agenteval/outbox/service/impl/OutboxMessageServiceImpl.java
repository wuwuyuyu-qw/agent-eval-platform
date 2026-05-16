package com.wuyu.agenteval.outbox.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import com.wuyu.agenteval.outbox.entity.OutboxMessageEntity;
import com.wuyu.agenteval.outbox.enums.OutboxEventType;
import com.wuyu.agenteval.outbox.enums.OutboxMessageStatus;
import com.wuyu.agenteval.outbox.mapper.OutboxMessageMapper;
import com.wuyu.agenteval.outbox.service.OutboxMessageService;
import com.wuyu.agenteval.task.entity.AgentTaskEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OutboxMessageServiceImpl implements OutboxMessageService {

    private static final String AGGREGATE_TYPE_AGENT_TASK = "AGENT_TASK";
    private static final int DEFAULT_MAX_RETRY = 5;
    private static final int DEFAULT_DISPATCH_QUERY_LIMIT = 20;
    private static final int MAX_DISPATCH_QUERY_LIMIT = 100;
    private static final int MAX_BACKOFF_SECONDS = 60;

    private final OutboxMessageMapper outboxMessageMapper;
    private final ObjectMapper objectMapper;

    @Override
    public void createTaskCreatedMessage(AgentTaskEntity task) {
        if (task == null || task.getId() == null) {
            throw new BusinessException(ErrorCode.OUTBOX_MESSAGE_CREATE_FAILED, "task id is null when creating outbox message");
        }

        OutboxMessageEntity entity = new OutboxMessageEntity();
        entity.setMessageId(UUID.randomUUID().toString().replace("-", ""));
        entity.setAggregateType(AGGREGATE_TYPE_AGENT_TASK);
        entity.setAggregateId(task.getId());
        entity.setEventType(OutboxEventType.TASK_CREATED.name());
        entity.setPayload(buildTaskCreatedPayload(task));
        entity.setStatus(OutboxMessageStatus.PENDING.name());
        entity.setRetryCount(0);
        entity.setMaxRetry(DEFAULT_MAX_RETRY);
        entity.setNextRetryAt(LocalDateTime.now());

        int inserted = outboxMessageMapper.insert(entity);
        if (inserted != 1) {
            throw new BusinessException(ErrorCode.OUTBOX_MESSAGE_CREATE_FAILED, "outbox message insert affected rows is not 1");
        }
    }

    @Override
    public List<OutboxMessageEntity> listDispatchablePendingMessages(LocalDateTime now, int limit) {
        LocalDateTime queryTime = now == null ? LocalDateTime.now() : now;
        int safeLimit = normalizeLimit(limit);
        return outboxMessageMapper.selectList(new LambdaQueryWrapper<OutboxMessageEntity>()
                .eq(OutboxMessageEntity::getStatus, OutboxMessageStatus.PENDING.name())
                .le(OutboxMessageEntity::getNextRetryAt, queryTime)
                .orderByAsc(OutboxMessageEntity::getCreatedAt)
                .last("LIMIT " + safeLimit));
    }

    @Override
    public void markAsSent(Long outboxId) {
        if (outboxId == null) {
            return;
        }
        outboxMessageMapper.update(null, new LambdaUpdateWrapper<OutboxMessageEntity>()
                .eq(OutboxMessageEntity::getId, outboxId)
                .eq(OutboxMessageEntity::getStatus, OutboxMessageStatus.PENDING.name())
                .set(OutboxMessageEntity::getStatus, OutboxMessageStatus.SENT.name())
                .set(OutboxMessageEntity::getSentAt, LocalDateTime.now())
                .set(OutboxMessageEntity::getErrorMessage, null));
    }

    @Override
    public void markAsFailedOrPendingRetry(Long outboxId, String errorMessage) {
        if (outboxId == null) {
            return;
        }

        OutboxMessageEntity current = outboxMessageMapper.selectById(outboxId);
        if (current == null) {
            return;
        }

        int nextRetryCount = (current.getRetryCount() == null ? 0 : current.getRetryCount()) + 1;
        int maxRetry = current.getMaxRetry() == null ? DEFAULT_MAX_RETRY : current.getMaxRetry();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime retryAt = now.plusSeconds(computeBackoffSeconds(nextRetryCount));
        String normalizedError = StringUtils.hasText(errorMessage) ? trimError(errorMessage) : "dispatch failed";
        boolean reachMaxRetry = nextRetryCount >= maxRetry;

        outboxMessageMapper.update(null, new LambdaUpdateWrapper<OutboxMessageEntity>()
                .eq(OutboxMessageEntity::getId, outboxId)
                .set(OutboxMessageEntity::getStatus, reachMaxRetry ? OutboxMessageStatus.FAILED.name() : OutboxMessageStatus.PENDING.name())
                .set(OutboxMessageEntity::getRetryCount, nextRetryCount)
                .set(OutboxMessageEntity::getNextRetryAt, reachMaxRetry ? now.truncatedTo(ChronoUnit.SECONDS) : retryAt)
                .set(OutboxMessageEntity::getSentAt, null)
                .set(OutboxMessageEntity::getErrorMessage, normalizedError));
    }

    @Override
    public void markAsSkipped(Long outboxId, String reason) {
        if (outboxId == null) {
            return;
        }
        String normalizedReason = StringUtils.hasText(reason) ? trimError(reason) : "skipped";
        outboxMessageMapper.update(null, new LambdaUpdateWrapper<OutboxMessageEntity>()
                .eq(OutboxMessageEntity::getId, outboxId)
                .set(OutboxMessageEntity::getStatus, OutboxMessageStatus.SKIPPED.name())
                .set(OutboxMessageEntity::getErrorMessage, normalizedReason)
                .set(OutboxMessageEntity::getSentAt, null));
    }

    private String buildTaskCreatedPayload(AgentTaskEntity task) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("taskId", task.getId());
        payload.put("userId", task.getUserId());
        payload.put("requestId", task.getRequestId());
        payload.put("repoUrl", task.getRepoUrl());
        payload.put("branchName", task.getBranchName());
        payload.put("taskType", task.getTaskType());
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new BusinessException(ErrorCode.OUTBOX_MESSAGE_CREATE_FAILED, "failed to serialize outbox payload");
        }
    }

    private int normalizeLimit(int limit) {
        if (limit <= 0) {
            return DEFAULT_DISPATCH_QUERY_LIMIT;
        }
        return Math.min(limit, MAX_DISPATCH_QUERY_LIMIT);
    }

    private String trimError(String errorMessage) {
        return errorMessage.length() <= 1000 ? errorMessage : errorMessage.substring(0, 1000);
    }

    private int computeBackoffSeconds(int retryCount) {
        int exponent = Math.max(0, retryCount);
        int power = exponent >= 30 ? Integer.MAX_VALUE : (1 << exponent);
        return Math.min(MAX_BACKOFF_SECONDS, power);
    }
}
