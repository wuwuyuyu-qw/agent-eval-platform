package com.wuyu.agenteval.outbox.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "outbox.dispatcher")
public class OutboxDispatcherProperties {

    private boolean enabled = false;

    private long fixedDelayMs = 5000L;

    private int batchSize = 20;
}
