package com.wuyu.agenteval.common.ratelimit.aspect;

import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import com.wuyu.agenteval.common.ratelimit.annotation.RateLimit;
import com.wuyu.agenteval.common.ratelimit.config.RateLimitProperties;
import com.wuyu.agenteval.common.ratelimit.service.RateLimitService;
import com.wuyu.agenteval.common.ratelimit.support.RateLimitKeyResolver;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Aspect
@Component
@RequiredArgsConstructor
public class RateLimitAspect {

    private final RateLimitProperties rateLimitProperties;
    private final RateLimitService rateLimitService;
    private final RateLimitKeyResolver rateLimitKeyResolver;

    @Around("@annotation(rateLimit)")
    public Object around(ProceedingJoinPoint joinPoint, RateLimit rateLimit) throws Throwable {
        if (!rateLimitProperties.isEnabled()) {
            return joinPoint.proceed();
        }

        int limit = resolveLimit(rateLimit.limit(), rateLimitProperties.getDefaultLimit());
        int windowSeconds = resolveLimit(rateLimit.windowSeconds(), rateLimitProperties.getDefaultWindowSeconds());
        if (limit <= 0 || windowSeconds <= 0) {
            return joinPoint.proceed();
        }

        String name = resolveName(joinPoint, rateLimit);
        String key = rateLimitKeyResolver.resolveKey(name, rateLimit.dimension(), rateLimit.includePath(), windowSeconds);
        boolean allowed = rateLimitService.tryAcquire(key, limit, windowSeconds);
        if (!allowed) {
            throw new BusinessException(ErrorCode.RATE_LIMIT_EXCEEDED);
        }

        return joinPoint.proceed();
    }

    private String resolveName(ProceedingJoinPoint joinPoint, RateLimit rateLimit) {
        if (StringUtils.hasText(rateLimit.name())) {
            return rateLimit.name().trim();
        }
        MethodSignature methodSignature = (MethodSignature) joinPoint.getSignature();
        return methodSignature.getDeclaringType().getSimpleName() + "." + methodSignature.getMethod().getName();
    }

    private int resolveLimit(int annotationValue, int defaultValue) {
        if (annotationValue > 0) {
            return annotationValue;
        }
        return Math.max(1, defaultValue);
    }
}
