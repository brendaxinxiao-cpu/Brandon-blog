package com.aurora.auth.social;

import com.aurora.auth.social.adapter.GiteeProfileAdapter;
import com.aurora.auth.social.adapter.SocialProfileAdapter;
import org.springframework.stereotype.Component;

@Component
public final class GiteeLoginStrategy implements SocialLoginStrategy {
    private final SocialProfileAdapter adapter = new GiteeProfileAdapter();

    public String provider() { return "gitee"; }
    public String displayName() { return "Gitee"; }
    public int loginType() { return 5; }
    public SocialProfileAdapter adapter() { return adapter; }
}
