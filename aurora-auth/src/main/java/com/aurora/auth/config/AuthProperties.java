package com.aurora.auth.config;

import java.net.URI;
import java.nio.file.Path;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("aurora.auth")
public record AuthProperties(URI issuer, URI blogRedirect, URI adminRedirect, Path jwkFile) {
    public AuthProperties {
        for (URI uri : new URI[]{issuer, blogRedirect, adminRedirect}) {
            if (uri == null || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getFragment() != null || uri.getQuery() != null
                    || !("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme())
                    && Set.of("127.0.0.1", "localhost", "[::1]").contains(uri.getHost())))) {
                throw new IllegalArgumentException("Use HTTPS or local loopback URLs without query or fragment");
            }
        }
        if (!issuer.getPath().isEmpty() || blogRedirect.equals(adminRedirect)) {
            throw new IllegalArgumentException("Issuer must be an origin and callbacks must be distinct");
        }
    }
}
