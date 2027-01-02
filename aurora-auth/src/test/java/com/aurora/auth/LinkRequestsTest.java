package com.aurora.auth;

import com.aurora.auth.social.LinkRequests;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

class LinkRequestsTest {
    private final LinkRequests requests = new LinkRequests();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockHttpSession session = new MockHttpSession();

    private String begin() {
        var github = CommonOAuth2Provider.GITHUB.getBuilder("github").clientId("local")
                .clientSecret("mock").redirectUri("{baseUrl}/login/oauth2/code/github").build();
        var form = new MockHttpServletRequest("POST", "/account/bind/github");
        form.setSession(session);
        var uri = requests.begin(new InMemoryClientRegistrationRepository(github), "github", 10L, form, response);
        String state = UriComponentsBuilder.fromUriString(uri).build().getQueryParams().getFirst("state");
        return java.net.URLDecoder.decode(state, java.nio.charset.StandardCharsets.UTF_8);
    }

    private MockHttpServletRequest callback(String state) {
        var request = new MockHttpServletRequest("GET", "/login/oauth2/code/github");
        request.setSession(session);
        request.addParameter("state", state);
        requests.removeAuthorizationRequest(request, response);
        return request;
    }

    private void authenticate(String id) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(id, null, List.of()));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void ownerIsAvailableOnlyOnceWithMatchingState() {
        authenticate("10");
        String state = begin();
        assertThat(LinkRequests.verifiedOwner(callback("other"))).isNull();
        assertThat(LinkRequests.verifiedOwner(callback(state))).isEqualTo(10L);
        assertThat(LinkRequests.verifiedOwner(callback(state))).isNull();
    }

    @Test
    void cannotBindOnBehalfOfAnotherSessionOwner() {
        String state = begin();
        authenticate("11");
        assertThatThrownBy(() -> LinkRequests.verifiedOwner(callback(state)))
                .isInstanceOf(OAuth2AuthenticationException.class);
    }
}
