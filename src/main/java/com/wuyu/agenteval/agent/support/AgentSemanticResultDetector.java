package com.wuyu.agenteval.agent.support;

import org.springframework.util.StringUtils;

import java.util.Locale;

public class AgentSemanticResultDetector {

    private final boolean enabled;
    private boolean semanticFailureDetected;
    private boolean semanticSuccessDetected;
    private String failureReason;
    private String successReason;

    public AgentSemanticResultDetector(boolean enabled) {
        this.enabled = enabled;
    }

    public synchronized void onLine(String line) {
        if (!enabled || !StringUtils.hasText(line)) {
            return;
        }
        String normalized = normalize(line);
        if (!StringUtils.hasText(normalized)) {
            return;
        }

        String detectedFailureReason = detectFailureReason(normalized);
        if (StringUtils.hasText(detectedFailureReason)) {
            semanticFailureDetected = true;
            if (!StringUtils.hasText(failureReason)) {
                failureReason = detectedFailureReason;
            }
        }

        String detectedSuccessReason = detectSuccessReason(normalized);
        if (StringUtils.hasText(detectedSuccessReason)) {
            semanticSuccessDetected = true;
            if (!StringUtils.hasText(successReason)) {
                successReason = detectedSuccessReason;
            }
        }
    }

    public synchronized SemanticResult snapshot() {
        return new SemanticResult(
                enabled,
                semanticFailureDetected,
                semanticSuccessDetected,
                failureReason,
                successReason
        );
    }

    private String detectFailureReason(String normalized) {
        if (contains(normalized, "触发熔断")) {
            return "triggered circuit break";
        }
        if (contains(normalized, "最终状态:circuit_break")
                || contains(normalized, "final status:circuit_break")
                || contains(normalized, "circuit_break")
                || contains(normalized, "circuit break")) {
            return "circuit_break";
        }
        if (contains(normalized, "测试是否通过:false")
                || contains(normalized, "test passed:false")
                || contains(normalized, "passed=false")
                || contains(normalized, "is_passed=false")) {
            return "test passed false";
        }
        return null;
    }

    private String detectSuccessReason(String normalized) {
        if (contains(normalized, "测试是否通过:true")
                || contains(normalized, "test passed:true")
                || contains(normalized, "passed=true")
                || contains(normalized, "is_passed=true")) {
            return "test passed true";
        }
        if (contains(normalized, "最终状态:success")
                || contains(normalized, "final status:success")) {
            return "final status success";
        }
        return null;
    }

    private String normalize(String line) {
        String normalized = line
                .trim()
                .replace('\uFF1A', ':')
                .replaceAll("\\s+", " ")
                .replaceAll("\\s*:\\s*", ":")
                .toLowerCase(Locale.ROOT);
        return normalized;
    }

    private boolean contains(String normalized, String pattern) {
        return normalized.contains(pattern);
    }

    public record SemanticResult(
            boolean enabled,
            boolean semanticFailureDetected,
            boolean semanticSuccessDetected,
            String failureReason,
            String successReason
    ) {
    }
}
