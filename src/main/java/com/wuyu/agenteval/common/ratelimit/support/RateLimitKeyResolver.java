package com.wuyu.agenteval.common.ratelimit.support;

import com.wuyu.agenteval.common.ratelimit.annotation.RateLimitDimension;
import com.wuyu.agenteval.common.ratelimit.config.RateLimitProperties;
import com.wuyu.agenteval.common.security.AuthUser;
import com.wuyu.agenteval.common.security.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Locale;

@Component
@RequiredArgsConstructor
public class RateLimitKeyResolver {

    private final RateLimitProperties rateLimitProperties;

    public String resolveKey(String name, RateLimitDimension dimension, boolean includePath, int windowSeconds) {
        String keyPrefix = sanitizeSegment(defaultIfBlank(rateLimitProperties.getKeyPrefix(), "agent-eval:rate-limit"));
        String methodName = sanitizeSegment(defaultIfBlank(name, "unknown"));
        HttpServletRequest request = getCurrentRequest();
        String identity = resolveIdentity(dimension, request);
        long windowSlot = (System.currentTimeMillis() / 1000) / Math.max(1, windowSeconds);
        StringBuilder keyBuilder = new StringBuilder()
                .append(keyPrefix)
                .append(":")
                .append(methodName)
                .append(":")
                .append(dimension.name())
                .append(":")
                .append(identity)
                .append(":")
                .append(windowSlot);

        if (includePath) {
            keyBuilder.append(":").append(resolvePath(request));
        }
        return keyBuilder.toString();
    }

    private String resolveIdentity(RateLimitDimension dimension, HttpServletRequest request) {
        AuthUser authUser = UserContext.get();
        Long userId = authUser == null ? null : authUser.getUserId();
        String ip = resolveClientIp(request);

        return switch (dimension) {
            case USER -> userId == null ? "anonymous" : "u" + userId;
            case IP -> ip;
            case USER_OR_IP -> userId == null ? ip : "u" + userId;
        };
    }

    private String resolvePath(HttpServletRequest request) {
        if (request == null || !StringUtils.hasText(request.getRequestURI())) {
            return "unknown_path";
        }
        return sanitizeSegment(request.getRequestURI());
    }

    private HttpServletRequest getCurrentRequest() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attributes == null ? null : attributes.getRequest();
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown_ip";
        }
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(xForwardedFor)) {
            String first = xForwardedFor.split(",")[0].trim();
            if (StringUtils.hasText(first)) {
                return sanitizeSegment(first);
            }
        }
        return sanitizeSegment(defaultIfBlank(request.getRemoteAddr(), "unknown_ip"));
    }

    private String sanitizeSegment(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_:\\-]", "_");
    }

    private String defaultIfBlank(String value, String defaultValue) {
        return StringUtils.hasText(value) ? value.trim() : defaultValue;
    }
}
