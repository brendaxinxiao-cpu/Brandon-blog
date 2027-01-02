package com.aurora.auth.social;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.*;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

/** Carry the verified owner only in Spring's server-side, state-checked authorization request. */
@Component
public class LinkRequests implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    private static final String OWNER = LinkRequests.class.getName() + ".owner";
    private static final String EXPIRES = LinkRequests.class.getName() + ".expires";
    private final HttpSessionOAuth2AuthorizationRequestRepository sessions =
            new HttpSessionOAuth2AuthorizationRequestRepository();

    public String begin(ClientRegistrationRepository clients, String provider, long owner,
                        HttpServletRequest request, HttpServletResponse response) {
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(clients, "/oauth2/authorization");
        var authorization = OAuth2AuthorizationRequest.from(resolver.resolve(request, provider))
                .attributes(values -> {
                    values.put(OWNER, owner);
                    values.put(EXPIRES, Instant.now().plusSeconds(300).getEpochSecond());
                }).build();
        saveAuthorizationRequest(authorization, request, response);
        return authorization.getAuthorizationRequestUri();
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorization, HttpServletRequest request,
                                         HttpServletResponse response) {
        sessions.saveAuthorizationRequest(authorization, request, response);
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return sessions.loadAuthorizationRequest(request);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request, HttpServletResponse response) {
        var authorization = sessions.removeAuthorizationRequest(request, response);
        if (authorization != null && authorization.getAttribute(OWNER) != null) {
            request.setAttribute(OWNER, authorization.getAttribute(OWNER));
            request.setAttribute(EXPIRES, authorization.getAttribute(EXPIRES));
        }
        return authorization;
    }

    public static Long verifiedOwner(HttpServletRequest request) {
        Long id = (Long) request.getAttribute(OWNER);
        if (id == null) return null;
        var current = SecurityContextHolder.getContext().getAuthentication();
        if (current == null || !current.isAuthenticated() || !id.toString().equals(current.getName())
                || Instant.now().getEpochSecond() >= (Long) request.getAttribute(EXPIRES)) {
            throw AuthError.LINK_EXPIRED.exception();
        }
        return id;
    }
}
