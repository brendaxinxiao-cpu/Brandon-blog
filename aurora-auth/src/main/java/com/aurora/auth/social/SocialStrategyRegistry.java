package com.aurora.auth.social;

import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class SocialStrategyRegistry {
    private final Map<String, SocialLoginStrategy> strategies;

    public SocialStrategyRegistry(List<SocialLoginStrategy> implementations) {
        var registered = new TreeMap<String, SocialLoginStrategy>();
        var types = new HashSet<Integer>();
        for (var strategy : implementations) {
            // 1–3 are reserved for email, QQ and Weibo in the existing application.
            if (strategy.loginType() <= 3 || !types.add(strategy.loginType())
                    || !strategy.provider().matches("[a-z][a-z0-9-]{0,19}")
                    || registered.putIfAbsent(strategy.provider(), strategy) != null) {
                throw new IllegalArgumentException("Invalid or duplicate login strategy: " + strategy.provider());
            }
        }
        strategies = Collections.unmodifiableMap(registered);
    }

    public SocialLoginStrategy get(String provider) {
        var strategy = strategies.get(provider);
        if (strategy == null) throw AuthError.UNKNOWN_PROVIDER.exception();
        return strategy;
    }

    public Collection<SocialLoginStrategy> all() {
        return strategies.values();
    }
}
