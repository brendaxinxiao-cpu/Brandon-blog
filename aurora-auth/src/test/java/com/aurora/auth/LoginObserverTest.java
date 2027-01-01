package com.aurora.auth;

import com.aurora.auth.event.*;
import com.aurora.auth.repository.AccountRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class LoginObserverTest {
    private final AccountRepository repository = mock(AccountRepository.class);
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();

    @BeforeEach
    void registerObservers() {
        context.registerBean(AccountRepository.class, () -> repository);
        context.register(LoginEvents.class, LastLoginObserver.class, LoginAuditObserver.class);
        context.refresh();
    }

    @AfterEach
    void close() {
        context.close();
    }

    @Test
    void passwordLoginNotifiesBothObservers(CapturedOutput output) {
        var auth = UsernamePasswordAuthenticationToken.authenticated("71", null, List.of());
        auth.setDetails(new WebAuthenticationDetails("192.0.2.15", "private-session"));
        var event = new InteractiveAuthenticationSuccessEvent(auth, getClass());
        context.publishEvent(event);

        verify(repository).recordLogin(71L, Instant.ofEpochMilli(event.getTimestamp()), "192.0.2.15");
        verifyNoMoreInteractions(repository);
        assertThat(output.getAll()).containsOnlyOnce("Login succeeded authId=71 provider=email")
                .doesNotContain("192.0.2.15", "private-session");
    }

    @Test
    void metadataFailureDoesNotBlockAuditOrSocialLogin(CapturedOutput output) {
        var user = new DefaultOAuth2User(List.of(), Map.of("sub", "72", "email", "private@example.org"), "sub");
        var auth = new OAuth2AuthenticationToken(user, List.of(), "gitee");
        var event = new InteractiveAuthenticationSuccessEvent(auth, getClass());
        doThrow(new DataAccessResourceFailureException("private-db-details"))
                .when(repository).recordLogin(eq(72L), any(), isNull());

        context.publishEvent(event);

        verify(repository).recordLogin(72L, Instant.ofEpochMilli(event.getTimestamp()), null);
        assertThat(output.getAll()).containsOnlyOnce("Login succeeded authId=72 provider=gitee")
                .contains("Could not update login metadata for authId=72")
                .doesNotContain("private@example.org", "private-db-details");
    }
}
