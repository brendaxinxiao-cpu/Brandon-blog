package com.aurora.auth;

import com.aurora.auth.social.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

import static org.assertj.core.api.Assertions.*;

class SocialStrategyTest {
    private final GitHubLoginStrategy github = new GitHubLoginStrategy();
    private final GiteeLoginStrategy gitee = new GiteeLoginStrategy();
    private final SocialStrategyRegistry registry = new SocialStrategyRegistry(List.of(github, gitee));

    @Test
    void usesProviderSpecificNamesAndStableSubjects() {
        var profile = new DefaultOAuth2User(List.of(), Map.of("id", 42, "login", "octo",
                "name", "Alice", "avatar_url", "https://example.org/a.png"), "id");
        assertThat(registry.get("github").convert(profile)).isEqualTo(
                new SocialUserInfo("github", "42", "octo", "https://example.org/a.png", ""));
        assertThat(registry.get("gitee").convert(profile).nickname()).isEqualTo("Alice");
        assertThat(github.loginType()).isEqualTo(4);
        assertThat(gitee.loginType()).isEqualTo(5);
    }

    @Test
    void adaptersNormalizeOptionalFieldsAndIgnoreProviderFromRemoteData() {
        var profile = new DefaultOAuth2User(List.of(), Map.of(
                "id", "42", "provider", "other", "login", " octo ", "name", "  ",
                "avatar_url", false, "email", " octo@example.org "), "id");
        assertThat(gitee.convert(profile)).isEqualTo(
                new SocialUserInfo("gitee", "42", "octo", "", "octo@example.org"));
        assertThat(github.convert(profile)).isEqualTo(
                new SocialUserInfo("github", "42", "octo", "", "octo@example.org"));
    }

    @Test
    void neitherProviderFallsBackToEmailForIdentity() {
        var profile = new DefaultOAuth2User(List.of(), Map.of("email", "shared@example.org"), "email");
        for (var strategy : registry.all()) {
            assertThatThrownBy(() -> strategy.convert(profile)).isInstanceOf(OAuth2AuthenticationException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-1", "0", "01", "null", "123456789012345678901", "octo"})
    void rejectsInvalidSubjects(String id) {
        var profile = new DefaultOAuth2User(List.of(), Map.of("login", "octo", "id", id), "login");
        assertThatThrownBy(() -> github.convert(profile)).isInstanceOf(OAuth2AuthenticationException.class)
                .extracting(e -> ((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo("invalid_subject");
    }

    @Test
    void refusesUnknownAndDuplicateProviders() {
        assertThatThrownBy(() -> registry.get("other")).isInstanceOf(OAuth2AuthenticationException.class);
        assertThatThrownBy(() -> new SocialStrategyRegistry(List.of(gitee, gitee)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
