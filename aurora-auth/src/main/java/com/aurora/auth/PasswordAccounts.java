package com.aurora.auth;

import com.aurora.auth.config.BusinessLogout;
import com.aurora.auth.repository.AccountRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class PasswordAccounts {
    private final AccountRepository accounts;
    private final PasswordEncoder encoder;
    private final BusinessLogout logout;
    private final org.springframework.session.FindByIndexNameSessionRepository<?> sessions;

    PasswordAccounts(AccountRepository accounts, PasswordEncoder encoder, BusinessLogout logout,
                     org.springframework.session.FindByIndexNameSessionRepository<?> sessions) {
        this.sessions = sessions;
        this.accounts = accounts;
        this.encoder = encoder;
        this.logout = logout;
    }

    static boolean valid(String password) {
        return !password.isBlank() && password.length() >= 12
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    @PostMapping("/register")
    String register(@RequestParam String username, @RequestParam String password, RedirectAttributes flash) {
        // No unverified email addresses or provider-prefixed names in self-registration.
        if (!username.matches("[a-zA-Z][a-zA-Z0-9_]{3,31}") || !valid(password)) {
            flash.addFlashAttribute("notice", "请检查用户名和密码格式");
        } else {
            try {
                accounts.createUser(username, encoder.encode(password), 1);
                flash.addFlashAttribute("notice", "注册成功，请登录");
            } catch (DuplicateKeyException duplicate) {
                flash.addFlashAttribute("notice", "该用户名不可用");
            }
        }
        return "redirect:/login";
    }

    @PostMapping("/account/password")
    String change(@RequestParam String current, @RequestParam String password, Authentication auth,
                  HttpServletRequest request, HttpServletResponse response, RedirectAttributes flash) {
        long id = Long.parseLong(auth.getName());
        var hash = accounts.activePassword(id);
        if (!valid(password) || hash.isEmpty() || !encoder.matches(current, hash.get())
                || !accounts.changePassword(id, hash.get(), encoder.encode(password))) {
            flash.addFlashAttribute("notice", "修改失败，请检查当前密码和新密码格式");
            return "redirect:/";
        }
        sessions.findByPrincipalName(auth.getName()).keySet().forEach(sessions::deleteById);
        logout.logout(request, response, auth);
        new SecurityContextLogoutHandler().logout(request, response, auth);
        return "redirect:/login?logout";
    }
}
