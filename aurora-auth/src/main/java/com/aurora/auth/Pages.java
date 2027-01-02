package com.aurora.auth;

import com.aurora.auth.service.SocialAccountService;
import com.aurora.auth.social.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.WebAttributes;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class Pages {
    private final ClientRegistrationRepository clients;
    private final SocialStrategyRegistry registry;
    private final SocialAccountService accounts;
    private final LinkRequests links;

    Pages(ObjectProvider<ClientRegistrationRepository> clients, SocialStrategyRegistry registry,
          SocialAccountService accounts, LinkRequests links) {
        this.clients = clients.getIfAvailable();
        this.registry = registry;
        this.accounts = accounts;
        this.links = links;
    }

    public record Platform(String id, String label) {}

    @ModelAttribute
    void platforms(Model model) {
        model.addAttribute("platforms", registry.all().stream()
                .filter(strategy -> clients != null && clients.findByRegistrationId(strategy.provider()) != null)
                .map(strategy -> new Platform(strategy.provider(), strategy.displayName())).toList());
    }

    @GetMapping("/login")
    String login(HttpServletRequest request, Model model) {
        var session = request.getSession(false);
        if (session != null && request.getParameter("error") != null) {
            Object failure = session.getAttribute(WebAttributes.AUTHENTICATION_EXCEPTION);
            session.removeAttribute(WebAttributes.AUTHENTICATION_EXCEPTION);
            String code = failure instanceof OAuth2AuthenticationException oauth
                    ? oauth.getError().getErrorCode() : "";
            model.addAttribute("notice", AuthError.publicMessage(code));
        }
        return "login";
    }

    @GetMapping({"/", "/signout"})
    String account(Principal principal, Model model, HttpServletRequest request) {
        long id = Long.parseLong(principal.getName());
        boolean manage = request.getServletPath().equals("/");
        model.addAttribute("manage", manage);
        boolean canLink = manage && accounts.canManage(id);
        model.addAttribute("canLink", canLink);
        if (canLink) model.addAttribute("bindings", accounts.bindings(id));
        return "account";
    }

    @PostMapping("/account/bind/{provider}")
    String bind(@PathVariable String provider, @RequestParam String password, Principal principal,
                HttpServletRequest request, HttpServletResponse response) {
        registry.get(provider);
        if (clients == null || clients.findByRegistrationId(provider) == null) {
            throw AuthError.UNKNOWN_PROVIDER.exception();
        }
        long id = Long.parseLong(principal.getName());
        accounts.confirmPassword(id, password);
        return "redirect:" + links.begin(clients, provider, id, request, response);
    }

    @PostMapping("/account/unbind/{provider}")
    String unbind(@PathVariable String provider, @RequestParam String password, Principal principal) {
        accounts.unbind(Long.parseLong(principal.getName()), provider, password);
        return "redirect:/";
    }

    @ExceptionHandler(OAuth2AuthenticationException.class)
    String error(OAuth2AuthenticationException error, RedirectAttributes redirect) {
        redirect.addFlashAttribute("notice", AuthError.publicMessage(error.getError().getErrorCode()));
        return "redirect:/";
    }
}
