package com.aurora.auth.event;

import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

@Component
public class LoginEvents {
    private final ApplicationEventPublisher events;

    public LoginEvents(ApplicationEventPublisher events) {
        this.events = events;
    }

    @EventListener
    public void authenticated(InteractiveAuthenticationSuccessEvent event) {
        var auth = event.getAuthentication();
        String provider;
        if (auth instanceof OAuth2AuthenticationToken oauth) provider = oauth.getAuthorizedClientRegistrationId();
        else if (auth instanceof UsernamePasswordAuthenticationToken) provider = "email";
        else return;
        String ip = auth.getDetails() instanceof WebAuthenticationDetails web ? web.getRemoteAddress() : null;
        events.publishEvent(new LoginSucceeded(Long.parseLong(auth.getName()), provider,
                Instant.ofEpochMilli(event.getTimestamp()), ip));
    }
}
