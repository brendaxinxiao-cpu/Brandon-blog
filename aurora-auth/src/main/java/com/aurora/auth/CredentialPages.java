package com.aurora.auth;

import com.aurora.auth.config.BusinessLogout;
import com.aurora.auth.repository.AccountRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
class CredentialPages {
    private final AccountRepository accounts;
    private final PasswordEncoder encoder;
    private final StringRedisTemplate redis;
    private final ObjectProvider<JavaMailSender> mail;
    private final String from;
    private final BusinessLogout logout;
    private final FindByIndexNameSessionRepository<?> sessions;
    private final SecureRandom random = new SecureRandom();

    CredentialPages(AccountRepository accounts, PasswordEncoder encoder, StringRedisTemplate redis,
                    ObjectProvider<JavaMailSender> mail, @Value("${AUTH_MAIL_FROM:}") String from,
                    BusinessLogout logout, FindByIndexNameSessionRepository<?> sessions) {
        this.accounts = accounts;
        this.encoder = encoder;
        this.redis = redis;
        this.mail = mail;
        this.from = from;
        this.logout = logout;
        this.sessions = sessions;
    }

    enum Action { register, reset }

    @GetMapping("/credentials")
    String form(@RequestParam Action action, Model model) {
        model.addAttribute("action", action.name());
        return "credentials";
    }

    private static String email(String input) {
        String raw = input.trim();
        if (raw.length() > 50 || !raw.matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+[.][A-Za-z]{2,}")) return null;
        return raw.toLowerCase(Locale.ROOT);
    }

    private static String key(Action action, String email) {
        return "aurora:auth:code:" + action + ":" + email;
    }

    @PostMapping("/credentials/code")
    String send(@RequestParam Action action, @RequestParam String username, Model model, HttpServletRequest request) {
        String email = email(username);
        model.addAttribute("username", email);
        var sender = mail.getIfAvailable();
        if (email == null) {
            model.addAttribute("notice", "请填写有效邮箱，最长 50 个字符。");
        } else if (sender == null || from.isBlank()) {
            model.addAttribute("notice", "邮件服务尚未配置，请联系管理员。");
        } else if (!allow("ip:" + request.getRemoteAddr(), 5) || !allow("mail:" + email, 1)) {
            model.addAttribute("notice", "发送频繁，请稍后重试。");
        } else {
            String code = Integer.toString(10000000 + random.nextInt(90000000));
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(email);
            message.setFrom(from);
            message.setSubject(action == Action.register ? "注册账号" : "重置密码");
            message.setText("验证码 " + code + "，5 分钟内仅可尝试一次。请勿转发。");
            redis.opsForValue().set(key(action, email), code, Duration.ofMinutes(5));
            try {
                sender.send(message);
                model.addAttribute("notice", "验证码已发送，请在 5 分钟内完成。");
            } catch (MailException failed) {
                redis.delete(key(action, email));
                model.addAttribute("notice", "邮件发送失败，请稍后重试。");
            }
        }
        return form(action, model);
    }

    private boolean allow(String target, int limit) {
        String key = "aurora:auth:limit:" + target;
        Long count = redis.opsForValue().increment(key);
        if (Long.valueOf(1).equals(count)) redis.expire(key, Duration.ofMinutes(1));
        return count != null && count <= limit;
    }

    @PostMapping("/credentials")
    String submit(@RequestParam Action action, @RequestParam String username, @RequestParam String code,
                  @RequestParam String password, Model model, HttpServletRequest request) {
        String email = email(username);
        model.addAttribute("username", email);
        if (!PasswordAccounts.valid(password)) {
            model.addAttribute("notice", "密码至少 12 个字符，最多 72 字节。");
        } else if (email == null || !code.equals(redis.opsForValue().getAndDelete(key(action, email)))) {
            model.addAttribute("notice", "验证码无效，请重新发送。");
        } else if (action == Action.register) {
            try {
                accounts.createUser(email, encoder.encode(password), 1);
                return "redirect:/login?registered";
            } catch (DuplicateKeyException duplicate) {
                model.addAttribute("notice", "该邮箱已注册，请登录或找回密码。");
            }
        } else {
            var credentials = accounts.passwordAccount(email);
            if (credentials.isPresent() && !credentials.get().account().disabled()) {
                var owner = credentials.get();
                return replace(owner.account().id(), owner.passwordHash(), password, request);
            }
            model.addAttribute("notice", "没有可重置的邮箱账号。");
        }
        return form(action, model);
    }

    private String replace(long id, String previous, String password, HttpServletRequest request) {
        if (!accounts.changePassword(id, previous, encoder.encode(password))) return "redirect:/login?error";
        String subject = Long.toString(id);
        logout.revoke(subject);
        sessions.findByPrincipalName(subject).keySet().forEach(sessions::deleteById);
        var session = request.getSession(false);
        if (session != null && request.getUserPrincipal() != null) session.invalidate();
        return "redirect:/login?changed";
    }
}
