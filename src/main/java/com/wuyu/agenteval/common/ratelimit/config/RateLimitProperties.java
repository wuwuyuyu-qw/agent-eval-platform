package com.wuyu.agenteval.common.ratelimit.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.rate-limit")
public class RateLimitProperties {

    private boolean enabled = true;

    private boolean failOpen = true;

    private String keyPrefix = "agent-eval:rate-limit";

    private int defaultWindowSeconds = 60;

    private int defaultLimit = 60;
}
