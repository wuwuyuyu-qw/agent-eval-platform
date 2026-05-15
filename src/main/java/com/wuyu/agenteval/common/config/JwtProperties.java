package com.wuyu.agenteval.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * JWT configuration properties loaded from application.yml.
 */
@Data
@Component
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {

    /**
     * JWT signing secret. Use a strong secret in production.
     */
    private String secret;

    /**
     * JWT expiration time in seconds.
     */
    private long expireSeconds = 7200L;
}
