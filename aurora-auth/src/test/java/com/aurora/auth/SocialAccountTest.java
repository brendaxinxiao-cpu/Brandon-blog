package com.aurora.auth;

import com.aurora.auth.repository.AccountRepository;
import com.aurora.auth.service.SocialAccountService;
import com.aurora.auth.social.*;
import java.util.List;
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
        db.execute("CREATE TABLE t_user_info(id INT AUTO_INCREMENT PRIMARY KEY, nickname VARCHAR(50), create_time TIMESTAMP, is_disable INT DEFAULT 0)");
        db.execute("CREATE TABLE t_user_auth(id INT AUTO_INCREMENT PRIMARY KEY, user_info_id INT, username VARCHAR(50) UNIQUE, password VARCHAR(100), login_type INT, create_time TIMESTAMP)");
        db.execute("CREATE TABLE t_user_social(provider VARCHAR(20), subject_id VARCHAR(64), auth_id INT, PRIMARY KEY(provider, subject_id), UNIQUE(auth_id, provider))");
        db.execute("CREATE TABLE t_user_role(user_id INT, role_id INT)");
        db.execute("CREATE TABLE t_role(id INT, role_name VARCHAR(20), is_disable INT)");
        db.update("INSERT INTO t_role VALUES (1, 'admin', 0), (8, 'user', 0)");
        db.update("INSERT INTO t_user_info(nickname) VALUES ('Owner')");
        db.update("INSERT INTO t_user_auth(user_info_id, username, password, login_type) VALUES (1, 'same@example.org', ?, 1)", passwords.encode("test-password"));
    }

    @Test
    void isolatesPlatformsAndNeverMergesByEmail() {
        long first = accounts.loginOrRegister(github);
        assertThat(first).isNotEqualTo(1L);
        assertThat(accounts.loginOrRegister(github)).isEqualTo(first);
        assertThat(accounts.loginOrRegister(gitee)).isNotIn(1L, first);
        assertThat(db.queryForList("SELECT role_id FROM t_user_role", Integer.class)).containsExactly(8, 8);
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
        db.update("UPDATE t_user_info SET is_disable=1");
        assertThatThrownBy(() -> accounts.loginOrRegister(github)).isInstanceOf(OAuth2AuthenticationException.class);
        assertThatThrownBy(() -> accounts.bind(1, gitee)).isInstanceOf(OAuth2AuthenticationException.class);
    }

    @Test
    void incompleteRegistrationRollsBack() {
        db.update("UPDATE t_role SET is_disable=1");
        assertThatThrownBy(() -> accounts.loginOrRegister(github)).isInstanceOf(IllegalStateException.class);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM t_user_info", Integer.class)).isOne();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM t_user_auth", Integer.class)).isOne();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM t_user_social", Integer.class)).isZero();
    }
}
