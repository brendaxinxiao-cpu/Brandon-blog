package com.aurora.auth.social;

import com.aurora.auth.social.adapter.SocialProfileAdapter;
import org.springframework.security.oauth2.core.user.OAuth2User;

public interface SocialLoginStrategy {
    String provider();
    String displayName();
    int loginType();
    SocialProfileAdapter adapter();

    default SocialUserInfo convert(OAuth2User profile) {
        return adapter().adapt(provider(), profile);
    }
}
