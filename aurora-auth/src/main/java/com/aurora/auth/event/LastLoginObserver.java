package com.aurora.auth.event;

import com.aurora.auth.repository.AccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

@Component
public class LastLoginObserver {
    private static final Logger log = LoggerFactory.getLogger(LastLoginObserver.class);
    private final AccountRepository repository;

    public LastLoginObserver(AccountRepository repository) {
        this.repository = repository;
    }

    @EventListener
    public void update(LoginSucceeded event) {
        try {
            repository.recordLogin(event.authId(), event.time(), event.address());
        } catch (DataAccessException failure) {
            log.warn("Could not update login metadata for authId={} ({})",
                    event.authId(), failure.getClass().getSimpleName());
        }
    }
}
