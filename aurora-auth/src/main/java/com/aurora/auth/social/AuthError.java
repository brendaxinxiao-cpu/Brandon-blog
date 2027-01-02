package com.aurora.auth.social;

import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

public enum AuthError {
    UNKNOWN_PROVIDER("unknown_provider", "未启用此登录平台"),
    INVALID_SUBJECT("invalid_subject", "无法确认第三方账号身份"),
    DISABLED("disabled", "账号不可用"),
    LINK_CONFLICT("link_conflict", "第三方账号或平台已绑定，请检查账号"),
    LINK_EXPIRED("link_expired", "绑定请求已过期，请重新发起"),
    PASSWORD_REQUIRED("password_required", "请先用原邮箱账号登录并确认密码");

    public final String code;
    public final String message;

    AuthError(String code, String message) {
        this.code = code;
        this.message = message;
    }

    public static String publicMessage(String code) {
        for (AuthError error : values()) {
            if (error.code.equals(code)) return error.message;
        }
        return "登录失败，请检查账号信息或重新授权";
    }

    public OAuth2AuthenticationException exception() {
        return new OAuth2AuthenticationException(new OAuth2Error(code), message);
    }
}
