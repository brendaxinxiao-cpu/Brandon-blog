package com.aurora.auth.service;

import com.aurora.auth.repository.AccountRepository;
import com.aurora.auth.social.*;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SocialAccountService {
    private final AccountRepository accounts;
    private final SocialStrategyRegistry registry;
    private final PasswordEncoder passwords;

    public SocialAccountService(AccountRepository accounts, SocialStrategyRegistry registry, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.registry = registry;
        this.passwords = passwords;
    }

    @Transactional
    public long loginOrRegister(SocialUserInfo identity) {
        var strategy = registry.get(identity.provider());
        var existing = accounts.findSocial(identity);
        if (existing.isPresent()) {
            if (existing.get().disabled()) throw AuthError.DISABLED.exception();
            return existing.get().id();
        }
        // Never infer ownership or privileges from a third-party email or nickname.
        String fallback = identity.provider() + "-" + identity.subject();
        String nickname = identity.nickname();
        if (nickname == null || !nickname.matches("[\\p{L}\\p{N}_. -]{1,50}")) nickname = fallback;
        try {
            long id = accounts.createUser(nickname, identity.provider() + ":" + identity.subject(), strategy.loginType());
            accounts.bind(id, identity);
            return id;
        } catch (DuplicateKeyException conflict) {
            throw AuthError.LINK_CONFLICT.exception();
        }
    }

    public boolean canManage(long id) {
        return accounts.activePassword(id).isPresent();
    }

    public List<String> bindings(long id) {
        return accounts.providers(id);
    }

    public void confirmPassword(long id, String password) {
        if (password == null || password.isBlank()
                || !accounts.activePassword(id).map(hash -> passwords.matches(password, hash)).orElse(false)) {
            throw AuthError.PASSWORD_REQUIRED.exception();
        }
    }

    @Transactional
    public void bind(long id, SocialUserInfo identity) {
        registry.get(identity.provider());
        if (accounts.activePassword(id).isEmpty()) throw AuthError.DISABLED.exception();
        // Both uniqueness constraints are enforced by the database, including concurrent requests.
        try {
            accounts.bind(id, identity);
        } catch (DuplicateKeyException conflict) {
            throw AuthError.LINK_CONFLICT.exception();
        }
    }

    @Transactional
    public void unbind(long id, String provider, String password) {
        registry.get(provider);
        confirmPassword(id, password);
        accounts.unbind(id, provider);
    }
}
