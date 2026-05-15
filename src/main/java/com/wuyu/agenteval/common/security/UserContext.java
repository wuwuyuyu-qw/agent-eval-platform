package com.wuyu.agenteval.common.security;

/**
 * Stores current authenticated user in ThreadLocal for request scope access.
 */
public final class UserContext {

    private static final ThreadLocal<AuthUser> USER_HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(AuthUser authUser) {
        USER_HOLDER.set(authUser);
    }

    public static AuthUser get() {
        return USER_HOLDER.get();
    }

    public static void clear() {
        USER_HOLDER.remove();
    }
}
