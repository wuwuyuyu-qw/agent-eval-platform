package com.wuyu.agenteval.common.ratelimit.service;

public interface RateLimitService {

    boolean tryAcquire(String key, int limit, int windowSeconds);
}
