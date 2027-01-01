package com.aurora.auth;

import com.aurora.auth.service.SocialAccountService;
import com.aurora.auth.social.LinkRequests;
import com.aurora.auth.social.SocialStrategyRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.userinfo.*;
import org.springframework.security.oauth2.core.user.*;
import org.springframework.stereotype.Service;

@Service
class SocialAccounts implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {
    private final DefaultOAuth2UserService remote = new DefaultOAuth2UserService();
    private final SocialStrategyRegistry registry;
    private final SocialAccountService accounts;
    private final HttpServletRequest request;

    SocialAccounts(SocialStrategyRegistry registry, SocialAccountService accounts, HttpServletRequest request) {
        this.registry = registry;
        this.accounts = accounts;
        this.request = request;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) {
        var strategy = registry.get(userRequest.getClientRegistration().getRegistrationId());
        var identity = strategy.convert(remote.loadUser(userRequest));
        Long owner = LinkRequests.verifiedOwner(request);
        if (owner == null) {
            owner = accounts.loginOrRegister(identity);
        } else {
            accounts.bind(owner, identity);
        }
        return new DefaultOAuth2User(AuthorityUtils.createAuthorityList("ROLE_USER"),
                Map.of("sub", owner.toString()), "sub");
    }
}
