package com.aurora.auth.social;

/** Provider metadata is untrusted. Only the provider-scoped subject identifies an account. */
public record SocialUserInfo(String provider, String subject, String nickname, String avatar, String email) {}
