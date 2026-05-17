package com.wuyu.agenteval.common.ratelimit.service.impl;

import com.wuyu.agenteval.common.ratelimit.config.RateLimitProperties;
import com.wuyu.agenteval.common.ratelimit.service.RateLimitService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Collections;

@Slf4j
@Service
@RequiredArgsConstructor
public class RedisRateLimitServiceImpl implements RateLimitService {

    private static final String LUA_SCRIPT = """
            local current = redis.call('incr', KEYS[1])
            if tonumber(current) == 1 then
                redis.call('expire', KEYS[1], ARGV[2])
            end
            if tonumber(current) > tonumber(ARGV[1]) then
                return 0
            else
                return 1
            end
            """;

    private final StringRedisTemplate stringRedisTemplate;
    private final RateLimitProperties rateLimitProperties;

    @Override
    public boolean tryAcquire(String key, int limit, int windowSeconds) {
        if (limit <= 0 || windowSeconds <= 0) {
            return true;
        }
        try {
            DefaultRedisScript<Long> script = new DefaultRedisScript<>();
            script.setScriptText(LUA_SCRIPT);
            script.setResultType(Long.class);
            Long allow = stringRedisTemplate.execute(
                    script,
                    Collections.singletonList(key),
                    String.valueOf(limit),
                    String.valueOf(windowSeconds)
            );
            return allow != null && allow == 1L;
        } catch (Exception ex) {
            if (rateLimitProperties.isFailOpen()) {
                log.warn("Rate limit redis unavailable, fail-open allow request, key={}", key, ex);
                return true;
            }
            log.warn("Rate limit redis unavailable, fail-open disabled reject request, key={}", key, ex);
            return false;
        }
    }
}
