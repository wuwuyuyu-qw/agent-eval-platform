package com.wuyu.agenteval.common.ratelimit.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimit {

    String name() default "";

    int limit() default -1;

    int windowSeconds() default -1;

    RateLimitDimension dimension() default RateLimitDimension.USER;

    boolean includePath() default true;
}
