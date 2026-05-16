package com.wuyu.agenteval.log.service;

import com.wuyu.agenteval.log.vo.TaskLogVO;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

public interface TaskLogService {

    TaskLogVO appendLog(Long taskId, String level, String eventType, String message, String workerId);

    List<TaskLogVO> listTaskLogsForCurrentUser(Long taskId, Long afterId, Integer limit);

    SseEmitter subscribeTaskLogs(Long taskId, Long lastEventId);
}
