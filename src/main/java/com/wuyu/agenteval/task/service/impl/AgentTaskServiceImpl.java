package com.wuyu.agenteval.task.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import com.wuyu.agenteval.common.result.PageVO;
import com.wuyu.agenteval.common.security.AuthUser;
import com.wuyu.agenteval.common.security.UserContext;
import com.wuyu.agenteval.log.enums.TaskLogEventType;
import com.wuyu.agenteval.log.enums.TaskLogLevel;
import com.wuyu.agenteval.log.service.TaskLogService;
import com.wuyu.agenteval.outbox.service.OutboxMessageService;
import com.wuyu.agenteval.report.service.TaskReportService;
import com.wuyu.agenteval.task.dto.CreateTaskDTO;
import com.wuyu.agenteval.task.entity.AgentTaskEntity;
import com.wuyu.agenteval.task.enums.TaskEvent;
import com.wuyu.agenteval.task.enums.TaskStatus;
import com.wuyu.agenteval.task.mapper.AgentTaskMapper;
import com.wuyu.agenteval.task.service.AgentTaskService;
import com.wuyu.agenteval.task.service.TaskEventLogService;
import com.wuyu.agenteval.task.service.TaskStatusMachine;
import com.wuyu.agenteval.task.vo.AgentTaskVO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentTaskServiceImpl implements AgentTaskService {

    private static final String DEFAULT_BRANCH_NAME = "main";
    private static final String DEFAULT_TASK_TYPE = "JAVA_MAVEN_TEST";
    private static final int DEFAULT_PAGE_NO = 1;
    private static final int DEFAULT_PAGE_SIZE = 10;
    private static final int MAX_PAGE_SIZE = 100;

    private final AgentTaskMapper agentTaskMapper;
    private final OutboxMessageService outboxMessageService;
    private final TaskLogService taskLogService;
    private final TaskReportService taskReportService;
    private final TaskStatusMachine taskStatusMachine;
    private final TaskEventLogService taskEventLogService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AgentTaskVO createTask(CreateTaskDTO createTaskDTO) {
        Long userId = currentUserId();
        String requestId = createTaskDTO.getRequestId().trim();
        String repoUrl = createTaskDTO.getRepoUrl().trim();
        String branchName = normalizeBranchName(createTaskDTO.getBranchName());
        String taskType = normalizeTaskType(createTaskDTO.getTaskType());

        AgentTaskEntity existed = findByUserIdAndRequestId(userId, requestId);
        if (existed != null) {
            return toVO(existed);
        }

        AgentTaskEntity entity = new AgentTaskEntity();
        entity.setUserId(userId);
        entity.setRequestId(requestId);
        entity.setRepoUrl(repoUrl);
        entity.setBranchName(branchName);
        entity.setTaskType(taskType);
        entity.setStatus(TaskStatus.WAITING_DISPATCH.name());
        entity.setVersion(0);
        entity.setAttemptCount(0);

        try {
            agentTaskMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            AgentTaskEntity duplicated = findByUserIdAndRequestId(userId, requestId);
            if (duplicated != null) {
                return toVO(duplicated);
            }
            throw new BusinessException(ErrorCode.DUPLICATE_REQUEST_HANDLED, "duplicate request is handled but task cannot be loaded");
        }

        outboxMessageService.createTaskCreatedMessage(entity);

        AgentTaskEntity created = agentTaskMapper.selectById(entity.getId());
        if (created == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "created task cannot be loaded");
        }
        appendTaskLogSafely(
                created.getId(),
                TaskLogLevel.INFO.name(),
                TaskLogEventType.TASK_CREATED.name(),
                "Task created and waiting for dispatch",
                null
        );
        recordTaskEventSafely(
                created.getId(),
                created.getUserId(),
                TaskEvent.CREATE,
                null,
                TaskStatus.WAITING_DISPATCH,
                null,
                "Task created and waiting for dispatch"
        );
        return toVO(created);
    }

    @Override
    public AgentTaskVO getTaskDetail(Long taskId) {
        Long userId = currentUserId();
        AgentTaskEntity taskEntity = findByIdAndUserId(taskId, userId);
        if (taskEntity == null) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        }
        return toVO(taskEntity);
    }

    @Override
    public PageVO<AgentTaskVO> listMyTasks(Integer pageNo, Integer pageSize, String status) {
        Long userId = currentUserId();
        int safePageNo = normalizePageNo(pageNo);
        int safePageSize = normalizePageSize(pageSize);
        TaskStatus queryStatus = parseStatus(status);

        long total = agentTaskMapper.selectCount(buildBaseQuery(userId, queryStatus));
        if (total == 0L) {
            return PageVO.empty(safePageNo, safePageSize);
        }

        long offset = (long) (safePageNo - 1) * safePageSize;
        LambdaQueryWrapper<AgentTaskEntity> listQuery = buildBaseQuery(userId, queryStatus)
                .orderByDesc(AgentTaskEntity::getCreatedAt)
                .last("LIMIT " + offset + "," + safePageSize);
        List<AgentTaskVO> records = agentTaskMapper.selectList(listQuery)
                .stream()
                .map(this::toVO)
                .toList();
        return PageVO.of(safePageNo, safePageSize, total, records);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AgentTaskVO cancelTask(Long taskId) {
        Long userId = currentUserId();
        AgentTaskEntity taskEntity = findByIdAndUserId(taskId, userId);
        if (taskEntity == null) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        }

        TaskStatus currentStatus = TaskStatus.fromValue(taskEntity.getStatus());
        TaskStatus targetStatus = TaskStatus.CANCELED;
        taskStatusMachine.checkTransit(currentStatus, targetStatus);

        int updated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("user_id", userId)
                .in("status", TaskStatus.WAITING_DISPATCH.name(), TaskStatus.QUEUED.name())
                .set("status", targetStatus.name()));

        if (updated == 0) {
            AgentTaskEntity latest = findByIdAndUserId(taskId, userId);
            if (latest == null) {
                throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
            }
            throw new BusinessException(
                    ErrorCode.TASK_STATUS_ILLEGAL,
                    "task status does not allow cancellation: " + latest.getStatus()
            );
        }

        AgentTaskEntity cancelled = findByIdAndUserId(taskId, userId);
        if (cancelled == null) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        }
        appendTaskLogSafely(
                cancelled.getId(),
                TaskLogLevel.WARN.name(),
                TaskLogEventType.TASK_CANCELLED.name(),
                "Task cancelled by user",
                null
        );
        recordTaskEventSafely(
                cancelled.getId(),
                cancelled.getUserId(),
                TaskEvent.CANCEL,
                currentStatus,
                targetStatus,
                null,
                "Task cancelled by user"
        );
        generateTaskReportSafely(cancelled.getId());
        return toVO(cancelled);
    }

    @Override
    public AgentTaskEntity getTaskById(Long taskId) {
        return agentTaskMapper.selectById(taskId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean markQueuedIfWaitingDispatch(Long taskId) {
        AgentTaskEntity taskEntity = agentTaskMapper.selectById(taskId);
        if (taskEntity == null) {
            return false;
        }

        TaskStatus currentStatus = TaskStatus.fromValue(taskEntity.getStatus());
        if (currentStatus != TaskStatus.WAITING_DISPATCH) {
            return false;
        }

        taskStatusMachine.checkTransit(currentStatus, TaskStatus.QUEUED);

        int updated = agentTaskMapper.update(null, new UpdateWrapper<AgentTaskEntity>()
                .eq("id", taskId)
                .eq("status", TaskStatus.WAITING_DISPATCH.name())
                .set("status", TaskStatus.QUEUED.name()));
        if (updated == 1) {
            appendTaskLogSafely(
                    taskId,
                    TaskLogLevel.INFO.name(),
                    TaskLogEventType.TASK_QUEUED.name(),
                    "Task dispatched to queue",
                    null
            );
            recordTaskEventSafely(
                    taskEntity.getId(),
                    taskEntity.getUserId(),
                    TaskEvent.ENQUEUE,
                    currentStatus,
                    TaskStatus.QUEUED,
                    null,
                    "Task dispatched to queue"
            );
        }
        return updated == 1;
    }

    private void recordTaskEventSafely(Long taskId,
                                       Long userId,
                                       TaskEvent event,
                                       TaskStatus fromStatus,
                                       TaskStatus toStatus,
                                       String workerId,
                                       String reason) {
        try {
            taskEventLogService.record(taskId, userId, event, fromStatus, toStatus, workerId, reason);
        } catch (Exception ex) {
            log.warn("Record task event failed but main flow continues, taskId={}, event={}", taskId, event, ex);
        }
    }

    private void appendTaskLogSafely(Long taskId, String level, String eventType, String message, String workerId) {
        try {
            taskLogService.appendLog(taskId, level, eventType, message, workerId);
        } catch (Exception ex) {
            log.warn("Append task log failed but main flow continues, taskId={}, eventType={}", taskId, eventType, ex);
        }
    }

    private void generateTaskReportSafely(Long taskId) {
        try {
            taskReportService.generateReportForFinishedTask(taskId);
        } catch (Exception ex) {
            log.warn("Generate task report failed but main flow continues, taskId={}", taskId, ex);
        }
    }

    private AgentTaskEntity findByUserIdAndRequestId(Long userId, String requestId) {
        return agentTaskMapper.selectOne(new LambdaQueryWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getUserId, userId)
                .eq(AgentTaskEntity::getRequestId, requestId)
                .last("LIMIT 1"));
    }

    private AgentTaskEntity findByIdAndUserId(Long taskId, Long userId) {
        return agentTaskMapper.selectOne(new LambdaQueryWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getId, taskId)
                .eq(AgentTaskEntity::getUserId, userId)
                .last("LIMIT 1"));
    }

    private LambdaQueryWrapper<AgentTaskEntity> buildBaseQuery(Long userId, TaskStatus status) {
        LambdaQueryWrapper<AgentTaskEntity> queryWrapper = new LambdaQueryWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getUserId, userId);
        if (status != null) {
            queryWrapper.eq(AgentTaskEntity::getStatus, status.name());
        }
        return queryWrapper;
    }

    private TaskStatus parseStatus(String status) {
        if (!StringUtils.hasText(status)) {
            return null;
        }
        return TaskStatus.fromValue(status);
    }

    private int normalizePageNo(Integer pageNo) {
        if (pageNo == null || pageNo < 1) {
            return DEFAULT_PAGE_NO;
        }
        return pageNo;
    }

    private int normalizePageSize(Integer pageSize) {
        if (pageSize == null || pageSize < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(pageSize, MAX_PAGE_SIZE);
    }

    private String normalizeBranchName(String branchName) {
        if (!StringUtils.hasText(branchName)) {
            return DEFAULT_BRANCH_NAME;
        }
        return branchName.trim();
    }

    private String normalizeTaskType(String taskType) {
        if (!StringUtils.hasText(taskType)) {
            return DEFAULT_TASK_TYPE;
        }
        return taskType.trim();
    }

    private Long currentUserId() {
        AuthUser authUser = UserContext.get();
        if (authUser == null || authUser.getUserId() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "user not authenticated");
        }
        return authUser.getUserId();
    }

    private AgentTaskVO toVO(AgentTaskEntity entity) {
        AgentTaskVO vo = new AgentTaskVO();
        vo.setId(entity.getId());
        vo.setUserId(entity.getUserId());
        vo.setRequestId(entity.getRequestId());
        vo.setRepoUrl(entity.getRepoUrl());
        vo.setBranchName(entity.getBranchName());
        vo.setTaskType(entity.getTaskType());
        vo.setStatus(entity.getStatus());
        vo.setErrorMessage(entity.getErrorMessage());
        vo.setCreatedAt(entity.getCreatedAt());
        vo.setUpdatedAt(entity.getUpdatedAt());
        vo.setStartedAt(entity.getStartedAt());
        vo.setFinishedAt(entity.getFinishedAt());
        return vo;
    }
}
