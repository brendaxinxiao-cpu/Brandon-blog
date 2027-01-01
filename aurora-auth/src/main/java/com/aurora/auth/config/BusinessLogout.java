package com.aurora.auth.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;

@Component
public class BusinessLogout implements LogoutHandler {
    // Shared with the JDK 8 API's RedisConstant.
    private static final String BUSINESS_SESSION = "aurora:auth:business:";
    private static final String LOGIN_USER = "login_user";
    private final StringRedisTemplate redis;

    public BusinessLogout(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        if (authentication == null) return;
        String id = authentication.getName();
        redis.delete(BUSINESS_SESSION + id);
        redis.opsForHash().delete(LOGIN_USER, id);
    }
}
