package com.aurora.auth.social.adapter;

import com.aurora.auth.social.SocialUserInfo;
import org.springframework.security.oauth2.core.user.OAuth2User;

@FunctionalInterface
public interface SocialProfileAdapter {
    SocialUserInfo adapt(String provider, OAuth2User profile);
}
