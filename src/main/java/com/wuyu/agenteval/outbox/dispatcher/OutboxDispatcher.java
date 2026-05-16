package com.wuyu.agenteval.outbox.dispatcher;

import com.wuyu.agenteval.outbox.entity.OutboxMessageEntity;
import com.wuyu.agenteval.outbox.service.OutboxMessageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxDispatcher {

    private static final int DISPATCH_BATCH_SIZE = 20;

    private final OutboxMessageService outboxMessageService;

    /**
     * Manual one-shot dispatcher entry for future integration tests.
     * Current phase only logs "would dispatch" and keeps message status unchanged by default.
     */
    public void dispatchPendingMessagesOnce() {
        List<OutboxMessageEntity> pendingMessages = outboxMessageService
                .listDispatchablePendingMessages(LocalDateTime.now(), DISPATCH_BATCH_SIZE);
        if (pendingMessages.isEmpty()) {
            log.debug("No outbox pending messages to dispatch.");
            return;
        }

        for (OutboxMessageEntity message : pendingMessages) {
            log.info(
                    "Would dispatch outbox message: messageId={}, eventType={}, aggregateType={}, aggregateId={}",
                    message.getMessageId(),
                    message.getEventType(),
                    message.getAggregateType(),
                    message.getAggregateId()
            );
        }
    }
}
