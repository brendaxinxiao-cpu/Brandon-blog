package com.aurora.auth;

import com.aurora.auth.repository.AccountRepository;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;

@Service
class Accounts implements UserDetailsService {
    private final AccountRepository repository;

    Accounts(AccountRepository repository) {
        this.repository = repository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        var credentials = repository.passwordAccount(username)
                .orElseThrow(() -> new UsernameNotFoundException("Unknown account"));
        return User.withUsername(Long.toString(credentials.account().id()))
                .password(credentials.passwordHash()).roles("USER")
                .disabled(credentials.account().disabled()).build();
    }
}
