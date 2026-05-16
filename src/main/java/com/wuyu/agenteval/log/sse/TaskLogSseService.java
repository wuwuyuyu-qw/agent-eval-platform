package com.wuyu.agenteval.log.sse;

import com.wuyu.agenteval.log.vo.TaskLogVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
@Service
public class TaskLogSseService {

    private static final long DEFAULT_SSE_TIMEOUT_MS = 30L * 60L * 1000L;

    private final Map<String, CopyOnWriteArrayList<SseEmitter>> emitterStore = new ConcurrentHashMap<>();

    public SseEmitter register(Long taskId, Long userId) {
        String key = buildKey(taskId, userId);
        SseEmitter emitter = new SseEmitter(DEFAULT_SSE_TIMEOUT_MS);
        emitterStore.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>()).add(emitter);

        emitter.onCompletion(() -> removeEmitter(key, emitter));
        emitter.onTimeout(() -> removeEmitter(key, emitter));
        emitter.onError(ex -> removeEmitter(key, emitter));
        return emitter;
    }

    public boolean sendConnected(SseEmitter emitter, Long taskId, Long userId) {
        return sendEvent(emitter, SseEmitter.event()
                .name("connected")
                .data("connected taskId=" + taskId + ", userId=" + userId));
    }

    public boolean sendTaskLog(SseEmitter emitter, TaskLogVO log) {
        if (log == null) {
            return true;
        }
        return sendEvent(emitter, SseEmitter.event()
                .name("task-log")
                .id(String.valueOf(log.getId()))
                .data(log));
    }

    public void publish(TaskLogVO log) {
        if (log == null || log.getTaskId() == null || log.getUserId() == null) {
            return;
        }
        String key = buildKey(log.getTaskId(), log.getUserId());
        List<SseEmitter> emitters = emitterStore.get(key);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }

        for (SseEmitter emitter : emitters) {
            if (!sendTaskLog(emitter, log)) {
                removeEmitter(key, emitter);
            }
        }
    }

    private boolean sendEvent(SseEmitter emitter, SseEmitter.SseEventBuilder eventBuilder) {
        try {
            emitter.send(eventBuilder);
            return true;
        } catch (IOException ex) {
            try {
                emitter.completeWithError(ex);
            } catch (Exception ignored) {
                // ignored
            }
            log.debug("SSE send failed and emitter closed", ex);
            return false;
        }
    }

    private void removeEmitter(String key, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> emitters = emitterStore.get(key);
        if (emitters == null) {
            return;
        }
        emitters.remove(emitter);
        if (emitters.isEmpty()) {
            emitterStore.remove(key);
        }
    }

    private String buildKey(Long taskId, Long userId) {
        return taskId + ":" + userId;
    }
}
