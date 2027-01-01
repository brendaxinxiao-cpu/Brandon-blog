package com.aurora.auth.social;

import com.aurora.auth.social.adapter.GitHubProfileAdapter;
import com.aurora.auth.social.adapter.SocialProfileAdapter;
import org.springframework.stereotype.Component;

@Component
public final class GitHubLoginStrategy implements SocialLoginStrategy {
    private final SocialProfileAdapter adapter = new GitHubProfileAdapter();

    public String provider() { return "github"; }
    public String displayName() { return "GitHub"; }
    public int loginType() { return 4; }
    public SocialProfileAdapter adapter() { return adapter; }
}
