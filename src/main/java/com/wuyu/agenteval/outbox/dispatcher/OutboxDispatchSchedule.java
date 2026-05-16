package com.wuyu.agenteval.outbox.dispatcher;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "outbox.dispatcher", name = "enabled", havingValue = "true")
public class OutboxDispatchSchedule {

    private final OutboxDispatcher outboxDispatcher;

    @Scheduled(fixedDelayString = "${outbox.dispatcher.fixed-delay-ms:5000}")
    public void dispatch() {
        outboxDispatcher.dispatchPendingMessagesOnce();
    }
}
