package com.aurora.auth.social.adapter;

import org.springframework.security.oauth2.core.user.OAuth2User;

public final class GiteeProfileAdapter extends NumericIdProfileAdapter {
    @Override
    protected String nickname(OAuth2User user) {
        String name = text(user, "name");
        return name.isBlank() ? text(user, "login") : name;
    }
}
