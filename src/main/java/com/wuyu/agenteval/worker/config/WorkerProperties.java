package com.wuyu.agenteval.worker.config;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.util.Locale;
import java.util.UUID;

@Data
@Component
@ConfigurationProperties(prefix = "worker")
public class WorkerProperties {

    private boolean enabled = false;

    private String workerId;

    private int leaseSeconds = 60;

    private long heartbeatIntervalMs = 10000L;

    private int maxAttemptCount = 3;

    private boolean recoverExpiredEnabled = false;

    private long recoverFixedDelayMs = 15000L;

    private int claimRetryCount = 5;

    private long claimRetryIntervalMs = 300L;

    @PostConstruct
    public void initWorkerId() {
        if (StringUtils.hasText(workerId)) {
            workerId = workerId.trim();
            return;
        }
        workerId = buildDefaultWorkerId();
    }

    private String buildDefaultWorkerId() {
        String host = "unknown-host";
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
            // keep fallback host
        }
        long pid = -1L;
        try {
            pid = ManagementFactory.getRuntimeMXBean().getPid();
        } catch (Exception ignored) {
            // keep fallback pid
        }
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toLowerCase(Locale.ROOT);
        return host + "-" + pid + "-" + suffix;
    }
}
