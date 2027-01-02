package com.aurora.auth.social.adapter;

import org.springframework.security.oauth2.core.user.OAuth2User;

public final class GitHubProfileAdapter extends NumericIdProfileAdapter {
    @Override
    protected String nickname(OAuth2User user) { return text(user, "login"); }
}
