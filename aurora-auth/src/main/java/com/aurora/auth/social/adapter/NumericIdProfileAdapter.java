package com.aurora.auth.social.adapter;

import com.aurora.auth.social.AuthError;
import com.aurora.auth.social.SocialUserInfo;

import org.springframework.security.oauth2.core.user.OAuth2User;

/** Shared validation for providers whose immutable user ID is a positive integer. */
abstract class NumericIdProfileAdapter implements SocialProfileAdapter {
    protected abstract String nickname(OAuth2User user);

    @Override
    public final SocialUserInfo adapt(String provider, OAuth2User user) {
        String id = String.valueOf(user.getAttributes().get("id"));
        if (!id.matches("[1-9][0-9]{0,19}")) throw AuthError.INVALID_SUBJECT.exception();
        return new SocialUserInfo(provider, id, nickname(user), text(user, "avatar_url"), text(user, "email"));
    }

    protected static String text(OAuth2User user, String key) {
        return user.getAttributes().get(key) instanceof String value ? value.strip() : "";
    }
}
