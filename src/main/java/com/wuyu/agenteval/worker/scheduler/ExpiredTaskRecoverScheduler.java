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
@ConditionalOnProperty(prefix = "worker", name = {"enabled", "recover-expired-enabled"}, havingValue = "true")
public class ExpiredTaskRecoverScheduler {

    private final TaskWorkerService taskWorkerService;

    @Scheduled(fixedDelayString = "${worker.recover-fixed-delay-ms:15000}")
    public void recoverExpiredTasks() {
        try {
            int recovered = taskWorkerService.recoverExpiredRunningTasks();
            if (recovered > 0) {
                log.info("Recovered {} expired running tasks", recovered);
            }
        } catch (Exception ex) {
            log.error("Expired running task recover failed", ex);
        }
    }
}
