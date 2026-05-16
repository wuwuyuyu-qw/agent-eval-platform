package com.wuyu.agenteval.log.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import com.wuyu.agenteval.common.security.AuthUser;
import com.wuyu.agenteval.common.security.UserContext;
import com.wuyu.agenteval.log.entity.TaskLogEntity;
import com.wuyu.agenteval.log.enums.TaskLogLevel;
import com.wuyu.agenteval.log.mapper.TaskLogMapper;
import com.wuyu.agenteval.log.service.TaskLogService;
import com.wuyu.agenteval.log.sse.TaskLogSseService;
import com.wuyu.agenteval.log.vo.TaskLogVO;
import com.wuyu.agenteval.task.entity.AgentTaskEntity;
import com.wuyu.agenteval.task.mapper.AgentTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class TaskLogServiceImpl implements TaskLogService {

    private static final int DEFAULT_LIMIT = 100;
    private static final int MAX_LIMIT = 500;
    private static final int MAX_MESSAGE_LENGTH = 2000;

    private final TaskLogMapper taskLogMapper;
    private final AgentTaskMapper agentTaskMapper;
    private final TaskLogSseService taskLogSseService;

    @Override
    public TaskLogVO appendLog(Long taskId, String level, String eventType, String message, String workerId) {
        if (taskId == null) {
            return null;
        }

        AgentTaskEntity task = agentTaskMapper.selectById(taskId);
        if (task == null) {
            log.warn("Append task log ignored because task {} does not exist", taskId);
            return null;
        }

        TaskLogEntity entity = new TaskLogEntity();
        entity.setTaskId(taskId);
        entity.setUserId(task.getUserId());
        entity.setLevel(normalizeLevel(level));
        entity.setEventType(normalizeEventType(eventType));
        entity.setMessage(normalizeMessage(message));
        entity.setWorkerId(StringUtils.hasText(workerId) ? workerId.trim() : null);
        taskLogMapper.insert(entity);

        TaskLogEntity persisted = taskLogMapper.selectById(entity.getId());
        TaskLogVO vo = persisted == null ? toVO(entity) : toVO(persisted);

        try {
            taskLogSseService.publish(vo);
        } catch (Exception ex) {
            log.warn("SSE publish failed for task log id {}", vo.getId(), ex);
        }
        return vo;
    }

    @Override
    public List<TaskLogVO> listTaskLogsForCurrentUser(Long taskId, Long afterId, Integer limit) {
        Long userId = currentUserId();
        ensureTaskOwned(taskId, userId);
        return listTaskLogs(taskId, userId, afterId, limit == null ? DEFAULT_LIMIT : limit);
    }

    @Override
    public SseEmitter subscribeTaskLogs(Long taskId, Long lastEventId) {
        Long userId = currentUserId();
        ensureTaskOwned(taskId, userId);

        SseEmitter emitter = taskLogSseService.register(taskId, userId);
        taskLogSseService.sendConnected(emitter, taskId, userId);

        if (lastEventId != null) {
            List<TaskLogVO> historyLogs = listTaskLogs(taskId, userId, lastEventId, MAX_LIMIT);
            for (TaskLogVO logVO : historyLogs) {
                boolean sent = taskLogSseService.sendTaskLog(emitter, logVO);
                if (!sent) {
                    break;
                }
            }
        }
        return emitter;
    }

    private void ensureTaskOwned(Long taskId, Long userId) {
        if (taskId == null) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        }
        AgentTaskEntity task = agentTaskMapper.selectOne(new LambdaQueryWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getId, taskId)
                .eq(AgentTaskEntity::getUserId, userId)
                .last("LIMIT 1"));
        if (task == null) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        }
    }

    private List<TaskLogVO> listTaskLogs(Long taskId, Long userId, Long afterId, Integer limit) {
        int safeLimit = normalizeLimit(limit);
        LambdaQueryWrapper<TaskLogEntity> queryWrapper = new LambdaQueryWrapper<TaskLogEntity>()
                .eq(TaskLogEntity::getTaskId, taskId)
                .eq(TaskLogEntity::getUserId, userId);
        if (afterId != null && afterId > 0L) {
            queryWrapper.gt(TaskLogEntity::getId, afterId);
        }
        queryWrapper.orderByAsc(TaskLogEntity::getId)
                .last("LIMIT " + safeLimit);

        return taskLogMapper.selectList(queryWrapper)
                .stream()
                .map(this::toVO)
                .toList();
    }

    private int normalizeLimit(Integer limit) {
        if (limit == null || limit < 1) {
            return DEFAULT_LIMIT;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    private String normalizeLevel(String level) {
        if (!StringUtils.hasText(level)) {
            return TaskLogLevel.INFO.name();
        }
        return level.trim().toUpperCase();
    }

    private String normalizeEventType(String eventType) {
        return StringUtils.hasText(eventType) ? eventType.trim().toUpperCase() : "UNKNOWN";
    }

    private String normalizeMessage(String message) {
        if (!StringUtils.hasText(message)) {
            return "N/A";
        }
        String trimmed = message.trim();
        return trimmed.length() <= MAX_MESSAGE_LENGTH ? trimmed : trimmed.substring(0, MAX_MESSAGE_LENGTH);
    }

    private Long currentUserId() {
        AuthUser authUser = UserContext.get();
        if (authUser == null || authUser.getUserId() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "user not authenticated");
        }
        return authUser.getUserId();
    }

    private TaskLogVO toVO(TaskLogEntity entity) {
        TaskLogVO vo = new TaskLogVO();
        vo.setId(entity.getId());
        vo.setTaskId(entity.getTaskId());
        vo.setUserId(entity.getUserId());
        vo.setLevel(entity.getLevel());
        vo.setEventType(entity.getEventType());
        vo.setMessage(entity.getMessage());
        vo.setWorkerId(entity.getWorkerId());
        vo.setCreatedAt(entity.getCreatedAt());
        return vo;
    }
}
