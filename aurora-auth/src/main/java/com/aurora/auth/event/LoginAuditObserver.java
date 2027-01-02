package com.aurora.auth.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class LoginAuditObserver {
    private static final Logger log = LoggerFactory.getLogger(LoginAuditObserver.class);

    @EventListener
    public void logSuccess(LoginSucceeded event) {
        log.info("Login succeeded authId={} provider={}", event.authId(), event.provider());
    }
}
