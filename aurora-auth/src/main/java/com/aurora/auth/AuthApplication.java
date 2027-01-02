package com.aurora.auth;

import com.aurora.auth.config.AuthProperties;
import com.aurora.auth.config.BusinessLogout;
import com.aurora.auth.social.LinkRequests;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.nio.file.Files;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.*;
import org.springframework.security.oauth2.server.authorization.client.*;
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configuration.OAuth2AuthorizationServerConfiguration;
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configurers.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.oauth2.server.authorization.settings.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;

import static org.springframework.security.config.Customizer.withDefaults;

@SpringBootApplication
@EnableConfigurationProperties(AuthProperties.class)
public class AuthApplication {
    public static void main(String[] args) {
        SpringApplication.run(AuthApplication.class, args);
    }

    @Bean
    @Order(1)
    SecurityFilterChain endpoints(HttpSecurity http) throws Exception {
        var server = OAuth2AuthorizationServerConfigurer.authorizationServer();
        http.securityMatcher(server.getEndpointsMatcher())
            .with(server, auth -> auth.oidc(withDefaults()))
            .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
            .exceptionHandling(errors -> errors.defaultAuthenticationEntryPointFor(
                new LoginUrlAuthenticationEntryPoint("/login"), new MediaTypeRequestMatcher(MediaType.TEXT_HTML)));
        return http.build();
    }

    @Bean
    SecurityFilterChain login(HttpSecurity http, ObjectProvider<ClientRegistrationRepository> providers,
                              SocialAccounts accounts, BusinessLogout logoutHandler, LinkRequests links) throws Exception {
        http.authorizeHttpRequests(auth -> auth.requestMatchers("/error", "/login", "/register", "/credentials", "/credentials/code", "/auth.css").permitAll()
                .anyRequest().authenticated())
            .formLogin(form -> form.loginPage("/login").permitAll())
            .logout(logout -> logout
                .addLogoutHandler(logoutHandler)
                .logoutSuccessUrl("/login?logout"));
        if (providers.getIfAvailable() != null) {
            http.oauth2Login(oauth -> oauth.loginPage("/login")
                    .authorizationEndpoint(endpoint -> endpoint.authorizationRequestRepository(links))
                    .userInfoEndpoint(info -> info.userService(accounts)));
        }
        return http.build();
    }

    @Bean
    BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    RegisteredClientRepository clients(AuthProperties properties) {
        return new InMemoryRegisteredClientRepository(client("blog", properties.blogRedirect().toString()),
                client("admin", properties.adminRedirect().toString()));
    }

    private RegisteredClient client(String name, String redirect) {
        return RegisteredClient.withId(name).clientId(name)
            .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri(redirect).scope("openid")
            .clientSettings(ClientSettings.builder().requireProofKey(true).build())
            .tokenSettings(TokenSettings.builder().authorizationCodeTimeToLive(java.time.Duration.ofMinutes(2))
                .accessTokenTimeToLive(java.time.Duration.ofMinutes(5)).build())
            .build();
    }

    @Bean
    AuthorizationServerSettings settings(AuthProperties properties) {
        return AuthorizationServerSettings.builder().issuer(properties.issuer().toString()).build();
    }

    @Bean
    OAuth2AuthorizationService authorizations(JdbcTemplate jdbc, RegisteredClientRepository clients) {
        // Fail before declaring a release healthy against the legacy view-based schema.
        jdbc.queryForList("SELECT id, username, password, login_type, is_disable FROM auth_account WHERE 1=0");
        jdbc.queryForList("SELECT provider, subject_id, auth_id FROM t_user_social WHERE 1=0");
        jdbc.queryForList("SELECT id FROM oauth2_authorization WHERE 1=0");
        return new JdbcOAuth2AuthorizationService(jdbc, clients);
    }

    @Bean
    JWKSource<SecurityContext> keys(AuthProperties properties) throws Exception {
        var key = RSAKey.parse(Files.readString(properties.jwkFile()));
        if (!key.isPrivate() || key.size() < 2048 || key.getKeyID() == null) {
            throw new IllegalArgumentException("Expected private RSA signing JWK with kid");
        }
        var set = new JWKSet(key);
        return (selector, context) -> selector.select(set);
    }

    @Bean
    JwtDecoder decoder(JWKSource<SecurityContext> keys) {
        return OAuth2AuthorizationServerConfiguration.jwtDecoder(keys);
    }
}
