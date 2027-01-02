package com.aurora.auth;

import com.aurora.auth.repository.AccountRepository;
import com.aurora.auth.service.SocialAccountService;
import com.aurora.auth.social.*;
import java.util.List;
import com.aurora.auth.config.BusinessLogout;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import static org.mockito.Mockito.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import static org.assertj.core.api.Assertions.*;

@SpringJUnitConfig(SocialAccountTest.Config.class)
class SocialAccountTest {
    @Configuration
    @EnableTransactionManagement
    @Import({AccountRepository.class, SocialAccountService.class})
    static class Config {
        @Bean JdbcTemplate jdbc() {
            return new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:accounts;MODE=MySQL;DB_CLOSE_DELAY=-1"));
        }
        @Bean DataSourceTransactionManager transactions(JdbcTemplate db) {
            return new DataSourceTransactionManager(db.getDataSource());
        }
        @Bean BCryptPasswordEncoder passwords() { return new BCryptPasswordEncoder(4); }
        @Bean SocialStrategyRegistry strategies() {
            return new SocialStrategyRegistry(List.of(new GitHubLoginStrategy(), new GiteeLoginStrategy()));
        }
    }

    @Autowired JdbcTemplate db;
    @Autowired SocialAccountService accounts;
    @Autowired BCryptPasswordEncoder passwords;

    private final SocialUserInfo github = new SocialUserInfo("github", "42", "Octo", "", "same@example.org");
    private final SocialUserInfo gitee = new SocialUserInfo("gitee", "42", "Octo", "", "same@example.org");

    @BeforeEach
    void setup() {
        db.execute("DROP ALL OBJECTS");
        db.execute("CREATE TABLE auth_account(id INT AUTO_INCREMENT PRIMARY KEY, username VARCHAR(191) UNIQUE, password VARCHAR(100), login_type INT, is_disable INT DEFAULT 0)");
        db.execute("CREATE TABLE t_user_social(provider VARCHAR(20), subject_id VARCHAR(64), auth_id INT, PRIMARY KEY(provider, subject_id), UNIQUE(auth_id, provider))");
        db.update("INSERT INTO auth_account(username, password, login_type) VALUES ('same@example.org', ?, 1)", passwords.encode("test-password"));
    }

    @Test
    void registersAndChangesPasswordWithoutAnyBlogTables() {
        var controller = new PasswordAccounts(new AccountRepository(db), passwords,
                org.mockito.Mockito.mock(com.aurora.auth.config.BusinessLogout.class),
                org.mockito.Mockito.mock(org.springframework.session.FindByIndexNameSessionRepository.class));
        var flash = new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap();
        controller.register("github:42", "long-test-password", flash);
        controller.register("someone", "short", flash);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM auth_account", Integer.class)).isOne();
        controller.register("someone", "long-test-password", flash);
        controller.register("someone", "other-test-password", flash);
        var repo = new AccountRepository(db);
        var created = repo.passwordAccount("someone").orElseThrow();
        assertThat(passwords.matches("long-test-password", created.passwordHash())).isTrue();
        var auth = org.springframework.security.authentication.UsernamePasswordAuthenticationToken
                .authenticated(String.valueOf(created.account().id()), null, List.of());
        var req = new org.springframework.mock.web.MockHttpServletRequest();
        var resp = new org.springframework.mock.web.MockHttpServletResponse();
        assertThat(controller.change("wrong", "updated-password", auth, req, resp, flash)).isEqualTo("redirect:/");
        assertThat(controller.change("long-test-password", "updated-password", auth, req, resp, flash))
                .isEqualTo("redirect:/login?logout");
        assertThat(passwords.matches("updated-password", repo.activePassword(created.account().id()).orElseThrow())).isTrue();
        assertThat(repo.changePassword(created.account().id(), created.passwordHash(), "stale")).isFalse();
    }

    @Test
    void isolatesPlatformsAndNeverMergesByEmail() {
        long first = accounts.loginOrRegister(github);
        assertThat(first).isNotEqualTo(1L);
        assertThat(accounts.loginOrRegister(github)).isEqualTo(first);
        assertThat(accounts.loginOrRegister(gitee)).isNotIn(1L, first);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM auth_account", Integer.class)).isEqualTo(3);
    }

    @Test
    void linkingDoesNotCreateAnAccountOrAllowReassignment() {
        accounts.confirmPassword(1, "test-password");
        accounts.bind(1, github);
        assertThat(accounts.loginOrRegister(github)).isEqualTo(1);
        assertThatThrownBy(() -> accounts.unbind(1, "github", "wrong"))
                .isInstanceOf(OAuth2AuthenticationException.class);
        assertThat(accounts.bindings(1)).containsExactly("github");
        accounts.unbind(1, "github", "test-password");
        long separate = accounts.loginOrRegister(github);
        assertThatThrownBy(() -> accounts.bind(1, github)).isInstanceOf(OAuth2AuthenticationException.class);
        assertThat(accounts.loginOrRegister(github)).isEqualTo(separate);
    }

    @Test
    void disabledOwnerCannotLoginOrLink() {
        accounts.bind(1, github);
        db.update("UPDATE auth_account SET is_disable=1");
        assertThatThrownBy(() -> accounts.loginOrRegister(github)).isInstanceOf(OAuth2AuthenticationException.class);
        assertThatThrownBy(() -> accounts.bind(1, gitee)).isInstanceOf(OAuth2AuthenticationException.class);
    }

    @Test
    void incompleteRegistrationRollsBack() {
        db.execute("ALTER TABLE t_user_social ADD CONSTRAINT reject_test CHECK (subject_id <> '42')");
        assertThatThrownBy(() -> accounts.loginOrRegister(github)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM auth_account", Integer.class)).isOne();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM t_user_social", Integer.class)).isZero();
    }

    @Test
    void emailCodesAreSingleUseAndBoundToPurpose() {
        var repo = new AccountRepository(db);
        var redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
        var sessions = mock(FindByIndexNameSessionRepository.class);
        var logout = mock(BusinessLogout.class);
        var controller = new CredentialPages(repo, passwords, redis, null, "", logout, sessions);
        var model = new ExtendedModelMap();
        var request = new MockHttpServletRequest();
        String email = "new@example.org";
        when(redis.opsForValue().getAndDelete("aurora:auth:code:register:" + email))
                .thenReturn("12345678").thenReturn(null);
        assertThat(controller.submit(CredentialPages.Action.register, email, "12345678",
                "first-password", model, request)).isEqualTo("redirect:/login?registered");
        assertThat(controller.submit(CredentialPages.Action.reset, email, "12345678",
                "other-password", model, request)).isEqualTo("credentials");
        var owner = repo.passwordAccount(email).orElseThrow();
        assertThat(passwords.matches("first-password", owner.passwordHash())).isTrue();
        when(redis.opsForValue().getAndDelete("aurora:auth:code:reset:" + email))
                .thenReturn("87654321").thenReturn(null);
        assertThat(controller.submit(CredentialPages.Action.reset, email, "87654321",
                "second-password", model, request)).isEqualTo("redirect:/login?changed");
        verify(logout).revoke(Long.toString(owner.account().id()));
        verify(sessions).findByPrincipalName(Long.toString(owner.account().id()));
        assertThat(controller.submit(CredentialPages.Action.reset, email, "87654321",
                "third-password", model, request)).isEqualTo("credentials");
        assertThat(passwords.matches("second-password", repo.passwordAccount(email).orElseThrow().passwordHash())).isTrue();
    }
}
