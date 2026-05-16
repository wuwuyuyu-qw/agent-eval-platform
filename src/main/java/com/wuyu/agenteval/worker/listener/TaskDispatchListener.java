package com.wuyu.agenteval.worker.listener;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wuyu.agenteval.worker.dto.TaskCreatedMessage;
import com.wuyu.agenteval.worker.service.TaskWorkerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "worker", name = "enabled", havingValue = "true")
public class TaskDispatchListener {

    private final ObjectMapper objectMapper;
    private final TaskWorkerService taskWorkerService;

    @RabbitListener(queues = "${app.rabbitmq.task.queue:agent.task.dispatch.queue}")
    public void onTaskCreatedMessage(String payload) {
        if (!StringUtils.hasText(payload)) {
            log.warn("Received empty task dispatch payload, ignore.");
            return;
        }

        try {
            TaskCreatedMessage message = objectMapper.readValue(payload, TaskCreatedMessage.class);
            Long taskId = message.getTaskId();
            if (taskId == null) {
                log.warn("Task dispatch message has null taskId, payload={}", payload);
                return;
            }

            boolean claimed = taskWorkerService.claimTask(taskId);
            if (claimed) {
                log.info("Worker claimed task {}, requestId={}", taskId, message.getRequestId());
            } else {
                log.info("Worker skip claim for task {}, maybe already handled/cancelled/not queued", taskId);
            }
        } catch (Exception ex) {
            log.error("Failed to consume task dispatch payload: {}", payload, ex);
        }
    }
}
