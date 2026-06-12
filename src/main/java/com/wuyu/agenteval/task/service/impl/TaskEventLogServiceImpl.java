package com.wuyu.agenteval.task.service.impl;

import com.wuyu.agenteval.task.entity.TaskEventLogEntity;
import com.wuyu.agenteval.task.enums.TaskEvent;
import com.wuyu.agenteval.task.enums.TaskStatus;
import com.wuyu.agenteval.task.mapper.TaskEventLogMapper;
import com.wuyu.agenteval.task.service.TaskEventLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class TaskEventLogServiceImpl implements TaskEventLogService {

    private static final int MAX_REASON_LENGTH = 1000;

    private final TaskEventLogMapper taskEventLogMapper;

    @Override
    public void record(Long taskId,
                       Long userId,
                       TaskEvent event,
                       TaskStatus fromStatus,
                       TaskStatus toStatus,
                       String workerId,
                       String reason) {
        if (taskId == null || event == null) {
            return;
        }
        try {
            TaskEventLogEntity entity = new TaskEventLogEntity();
            entity.setTaskId(taskId);
            entity.setUserId(userId);
            entity.setEvent(event.name());
            entity.setFromStatus(fromStatus == null ? null : fromStatus.name());
            entity.setToStatus(toStatus == null ? null : toStatus.name());
            entity.setWorkerId(StringUtils.hasText(workerId) ? workerId.trim() : null);
            entity.setReason(normalizeReason(reason));
            taskEventLogMapper.insert(entity);
        } catch (Exception ex) {
            log.warn("Record task event log failed, taskId={}, event={}", taskId, event, ex);
        }
    }

    private String normalizeReason(String reason) {
        if (!StringUtils.hasText(reason)) {
            return null;
        }
        String trimmed = reason.trim();
        return trimmed.length() <= MAX_REASON_LENGTH ? trimmed : trimmed.substring(0, MAX_REASON_LENGTH);
    }
}
