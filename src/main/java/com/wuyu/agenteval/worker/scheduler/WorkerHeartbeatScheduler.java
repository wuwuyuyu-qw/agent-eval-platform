package com.wuyu.agenteval.worker.scheduler;

import com.wuyu.agenteval.worker.service.TaskWorkerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "worker", name = "enabled", havingValue = "true")
public class WorkerHeartbeatScheduler {

    private final TaskWorkerService taskWorkerService;

    @Scheduled(fixedDelayString = "${worker.heartbeat-interval-ms:10000}")
    public void heartbeat() {
        try {
            taskWorkerService.heartbeatCurrentWorkerTasks();
        } catch (Exception ex) {
            log.error("Worker heartbeat execution failed", ex);
        }
    }
}
