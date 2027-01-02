package com.aurora.module.sso.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

@Data
@Configuration
@ConfigurationProperties(prefix = "sso")
public class SsoProperties {

    private Boolean enabled = true;

    private String issuer = "aurora-sso";

    private Long codeExpireSeconds = 300L;

    private Long accessTokenExpireSeconds = 7200L;

    private Long refreshTokenExpireSeconds = 2592000L;

    private List<ClientProperties> clients = new ArrayList<>();

    @Data
    public static class ClientProperties {

        private String clientId;

        private String clientSecret;

        private List<String> redirectUris = new ArrayList<>();

        private List<String> scopes = new ArrayList<>();
    }

}
