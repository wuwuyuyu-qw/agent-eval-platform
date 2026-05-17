package com.wuyu.agenteval.report.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import com.wuyu.agenteval.common.security.AuthUser;
import com.wuyu.agenteval.common.security.UserContext;
import com.wuyu.agenteval.report.dto.TaskLogStatsDTO;
import com.wuyu.agenteval.report.dto.TaskMetricsLogAggregateDTO;
import com.wuyu.agenteval.report.dto.TaskMetricsQueryDTO;
import com.wuyu.agenteval.report.dto.TaskMetricsTaskAggregateDTO;
import com.wuyu.agenteval.report.entity.TaskReportEntity;
import com.wuyu.agenteval.report.mapper.TaskReportMapper;
import com.wuyu.agenteval.report.service.TaskReportService;
import com.wuyu.agenteval.report.vo.TaskMetricsVO;
import com.wuyu.agenteval.report.vo.TaskReportVO;
import com.wuyu.agenteval.task.entity.AgentTaskEntity;
import com.wuyu.agenteval.task.enums.TaskStatus;
import com.wuyu.agenteval.task.mapper.AgentTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class TaskReportServiceImpl implements TaskReportService {

    private static final int MAX_TEXT_LENGTH = 1000;

    private final TaskReportMapper taskReportMapper;
    private final AgentTaskMapper agentTaskMapper;
    private final ObjectMapper objectMapper;

    @Override
    public TaskReportVO getTaskReport(Long taskId) {
        Long userId = currentUserId();
        AgentTaskEntity task = findTaskByIdAndUserId(taskId, userId);
        if (task == null) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        }

        TaskReportEntity existed = taskReportMapper.findByTaskIdAndUserId(taskId, userId);
        if (existed != null) {
            return toVO(existed);
        }

        TaskStatus taskStatus = TaskStatus.fromValue(task.getStatus());
        if (!isFinishedStatus(taskStatus)) {
            throw new BusinessException(ErrorCode.REPORT_NOT_READY);
        }

        TaskReportEntity generated = generateReportIfNeeded(task);
        if (generated == null) {
            throw new BusinessException(ErrorCode.REPORT_NOT_READY);
        }
        return toVO(generated);
    }

    @Override
    public void generateReportForFinishedTask(Long taskId) {
        if (taskId == null) {
            return;
        }
        AgentTaskEntity task = agentTaskMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        TaskStatus taskStatus = TaskStatus.fromValue(task.getStatus());
        if (!isFinishedStatus(taskStatus)) {
            return;
        }
        try {
            generateReportIfNeeded(task);
        } catch (Exception ex) {
            log.warn("Generate task report failed, taskId={}", taskId, ex);
        }
    }

    @Override
    public TaskMetricsVO getCurrentUserMetrics(TaskMetricsQueryDTO query) {
        Long userId = currentUserId();
        LocalDateTime from = query == null ? null : query.getFrom();
        LocalDateTime to = query == null ? null : query.getTo();
        validateTimeRange(from, to);

        TaskMetricsTaskAggregateDTO taskAggregate = taskReportMapper.aggregateTaskMetrics(userId, from, to);
        TaskMetricsLogAggregateDTO logAggregate = taskReportMapper.aggregateTaskLogMetrics(userId, from, to);

        TaskMetricsVO metricsVO = new TaskMetricsVO();
        metricsVO.setTotalTasks(nullableLong(taskAggregate == null ? null : taskAggregate.getTotalTasks()));
        metricsVO.setWaitingDispatchCount(nullableLong(taskAggregate == null ? null : taskAggregate.getWaitingDispatchCount()));
        metricsVO.setQueuedCount(nullableLong(taskAggregate == null ? null : taskAggregate.getQueuedCount()));
        metricsVO.setRunningCount(nullableLong(taskAggregate == null ? null : taskAggregate.getRunningCount()));
        metricsVO.setSuccessCount(nullableLong(taskAggregate == null ? null : taskAggregate.getSuccessCount()));
        metricsVO.setFailedCount(nullableLong(taskAggregate == null ? null : taskAggregate.getFailedCount()));
        metricsVO.setTimeoutCount(nullableLong(taskAggregate == null ? null : taskAggregate.getTimeoutCount()));
        metricsVO.setCancelledCount(nullableLong(taskAggregate == null ? null : taskAggregate.getCancelledCount()));
        metricsVO.setAvgDurationMs(nullableLong(taskAggregate == null ? null : taskAggregate.getAvgDurationMs()));
        metricsVO.setMaxDurationMs(nullableLong(taskAggregate == null ? null : taskAggregate.getMaxDurationMs()));
        metricsVO.setMinDurationMs(nullableLong(taskAggregate == null ? null : taskAggregate.getMinDurationMs()));
        metricsVO.setTotalLogCount(nullableLong(logAggregate == null ? null : logAggregate.getTotalLogCount()));
        metricsVO.setErrorLogCount(nullableLong(logAggregate == null ? null : logAggregate.getErrorLogCount()));
        metricsVO.setWarnLogCount(nullableLong(logAggregate == null ? null : logAggregate.getWarnLogCount()));
        metricsVO.setSuccessRate(calculateSuccessRate(metricsVO.getSuccessCount(), metricsVO.getTotalTasks()));
        return metricsVO;
    }

    private TaskReportEntity generateReportIfNeeded(AgentTaskEntity task) {
        TaskReportEntity existed = taskReportMapper.findByTaskId(task.getId());
        if (existed != null) {
            return existed;
        }

        TaskStatus taskStatus = TaskStatus.fromValue(task.getStatus());
        if (!isFinishedStatus(taskStatus)) {
            return null;
        }

        TaskLogStatsDTO logStats = taskReportMapper.aggregateTaskLogStats(task.getId());
        String lastErrorMessage = normalizeText(taskReportMapper.findLastErrorMessageByTaskId(task.getId()));
        if (!StringUtils.hasText(lastErrorMessage) && StringUtils.hasText(task.getErrorMessage())) {
            lastErrorMessage = truncate(task.getErrorMessage().trim(), MAX_TEXT_LENGTH);
        }

        TaskReportEntity entity = new TaskReportEntity();
        entity.setTaskId(task.getId());
        entity.setUserId(task.getUserId());
        entity.setRequestId(task.getRequestId());
        entity.setTaskStatus(taskStatus.name());
        entity.setSummary(buildSummary(taskStatus, task.getErrorMessage(), lastErrorMessage));
        entity.setAgentMode(inferAgentMode(task.getId()));
        entity.setWorkerId(task.getWorkerId());
        entity.setStartedAt(task.getStartedAt());
        entity.setFinishedAt(task.getFinishedAt());
        entity.setDurationMs(calculateDurationMs(task.getStartedAt(), task.getFinishedAt()));
        entity.setTotalLogCount(safeInt(logStats == null ? null : logStats.getTotalLogCount()));
        entity.setStdoutCount(safeInt(logStats == null ? null : logStats.getStdoutCount()));
        entity.setStderrCount(safeInt(logStats == null ? null : logStats.getStderrCount()));
        entity.setErrorCount(safeInt(logStats == null ? null : logStats.getErrorCount()));
        entity.setWarnCount(safeInt(logStats == null ? null : logStats.getWarnCount()));
        entity.setLastErrorMessage(lastErrorMessage);
        entity.setReportJson(buildReportJson(entity));

        try {
            taskReportMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            TaskReportEntity duplicated = taskReportMapper.findByTaskId(task.getId());
            if (duplicated != null) {
                return duplicated;
            }
            throw ex;
        }
        return taskReportMapper.findByTaskId(task.getId());
    }

    private AgentTaskEntity findTaskByIdAndUserId(Long taskId, Long userId) {
        if (taskId == null || userId == null) {
            return null;
        }
        return agentTaskMapper.selectOne(new LambdaQueryWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getId, taskId)
                .eq(AgentTaskEntity::getUserId, userId)
                .last("LIMIT 1"));
    }

    private void validateTimeRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "from cannot be later than to");
        }
    }

    private boolean isFinishedStatus(TaskStatus taskStatus) {
        return taskStatus == TaskStatus.SUCCESS
                || taskStatus == TaskStatus.FAILED
                || taskStatus == TaskStatus.TIMEOUT
                || taskStatus == TaskStatus.CANCELLED;
    }

    private String buildSummary(TaskStatus taskStatus, String taskErrorMessage, String lastErrorMessage) {
        return switch (taskStatus) {
            case SUCCESS -> "Task finished successfully.";
            case FAILED -> "Task failed: " + normalizeErrorSummary(taskErrorMessage, lastErrorMessage);
            case TIMEOUT -> "Task timed out: " + normalizeErrorSummary(taskErrorMessage, lastErrorMessage);
            case CANCELLED -> "Task was cancelled.";
            default -> "Task report is not ready.";
        };
    }

    private String normalizeErrorSummary(String taskErrorMessage, String lastErrorMessage) {
        if (StringUtils.hasText(taskErrorMessage)) {
            return truncate(taskErrorMessage.trim(), MAX_TEXT_LENGTH);
        }
        if (StringUtils.hasText(lastErrorMessage)) {
            return truncate(lastErrorMessage.trim(), MAX_TEXT_LENGTH);
        }
        return "unknown";
    }

    private Long calculateDurationMs(LocalDateTime startedAt, LocalDateTime finishedAt) {
        if (startedAt == null || finishedAt == null) {
            return null;
        }
        long value = Duration.between(startedAt, finishedAt).toMillis();
        return Math.max(value, 0L);
    }

    private String inferAgentMode(Long taskId) {
        String agentStartedMessage = taskReportMapper.findLastAgentStartedMessageByTaskId(taskId);
        if (!StringUtils.hasText(agentStartedMessage)) {
            return null;
        }
        String normalized = agentStartedMessage.toLowerCase(Locale.ROOT);
        if (normalized.contains("docker")) {
            return "docker";
        }
        if (normalized.contains("python")) {
            return "local-process";
        }
        return "unknown";
    }

    private String buildReportJson(TaskReportEntity entity) {
        Map<String, Object> root = new HashMap<>();
        root.put("taskId", entity.getTaskId());
        root.put("status", entity.getTaskStatus());
        root.put("durationMs", entity.getDurationMs());

        Map<String, Object> logSummary = new HashMap<>();
        logSummary.put("total", entity.getTotalLogCount());
        logSummary.put("stdout", entity.getStdoutCount());
        logSummary.put("stderr", entity.getStderrCount());
        logSummary.put("warn", entity.getWarnCount());
        logSummary.put("error", entity.getErrorCount());
        root.put("logSummary", logSummary);

        try {
            return objectMapper.writeValueAsString(root);
        } catch (JsonProcessingException ex) {
            log.warn("Serialize task report json failed, taskId={}", entity.getTaskId(), ex);
            return "{}";
        }
    }

    private TaskReportVO toVO(TaskReportEntity entity) {
        TaskReportVO vo = new TaskReportVO();
        vo.setId(entity.getId());
        vo.setTaskId(entity.getTaskId());
        vo.setUserId(entity.getUserId());
        vo.setRequestId(entity.getRequestId());
        vo.setTaskStatus(entity.getTaskStatus());
        vo.setSummary(entity.getSummary());
        vo.setAgentMode(entity.getAgentMode());
        vo.setWorkerId(entity.getWorkerId());
        vo.setDurationMs(entity.getDurationMs());
        vo.setStartedAt(entity.getStartedAt());
        vo.setFinishedAt(entity.getFinishedAt());
        vo.setTotalLogCount(entity.getTotalLogCount());
        vo.setStdoutCount(entity.getStdoutCount());
        vo.setStderrCount(entity.getStderrCount());
        vo.setErrorCount(entity.getErrorCount());
        vo.setWarnCount(entity.getWarnCount());
        vo.setLastErrorMessage(entity.getLastErrorMessage());
        vo.setReportJson(entity.getReportJson());
        vo.setCreatedAt(entity.getCreatedAt());
        vo.setUpdatedAt(entity.getUpdatedAt());
        return vo;
    }

    private Long currentUserId() {
        AuthUser authUser = UserContext.get();
        if (authUser == null || authUser.getUserId() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "user not authenticated");
        }
        return authUser.getUserId();
    }

    private Long nullableLong(Long value) {
        return value == null ? 0L : value;
    }

    private int safeInt(Long value) {
        if (value == null || value < 0L) {
            return 0;
        }
        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : value.intValue();
    }

    private Double calculateSuccessRate(Long successCount, Long totalTasks) {
        if (totalTasks == null || totalTasks <= 0L) {
            return 0D;
        }
        if (successCount == null || successCount <= 0L) {
            return 0D;
        }
        return successCount * 1.0D / totalTasks;
    }

    private String normalizeText(String value) {
        return StringUtils.hasText(value) ? truncate(value.trim(), MAX_TEXT_LENGTH) : null;
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
