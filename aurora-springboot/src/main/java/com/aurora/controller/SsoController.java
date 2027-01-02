package com.aurora.controller;

import com.aurora.entity.UserAuth;
import com.aurora.service.impl.BlogIdentityService;
import com.aurora.exception.BizException;
import com.aurora.mapper.UserAuthMapper;
import com.aurora.model.dto.UserDetailsDTO;
import com.aurora.model.dto.UserInfoDTO;
import com.aurora.model.vo.ResultVO;
import com.aurora.service.TokenService;
import com.aurora.service.impl.UserDetailServiceImpl;
import com.aurora.util.BeanCopyUtil;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.*;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.*;
import java.time.Duration;
import java.util.Map;

/** Only accept codes. The issuer, userinfo endpoint and callbacks are server-controlled. */
@RestController
@ConditionalOnProperty(name = "aurora.oidc.enabled", havingValue = "true")
public class SsoController {
    private final BlogIdentityService identities;
    private final UserAuthMapper users;
    private final UserDetailServiceImpl details;
    private final TokenService tokens;
    private final String issuer;
    private final String blog;
    private final String admin;
    private final RestTemplate http;

    public SsoController(BlogIdentityService identities, UserAuthMapper users, UserDetailServiceImpl details, TokenService tokens,
                         @Value("${AUTH_ISSUER}") String issuer,
                         @Value("${BLOG_REDIRECT_URI}") String blog,
                         @Value("${ADMIN_REDIRECT_URI}") String admin) {
        this.identities = identities;
        this.users = users;
        this.details = details;
        this.tokens = tokens;
        this.issuer = issuer;
        this.blog = blog;
        this.admin = admin;
        this.http = new RestTemplateBuilder().setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(6)).build();
    }

    @Data
    public static class Exchange {
        @NotNull @Pattern(regexp = "blog|admin")
        private String client;
        @NotBlank @Size(max = 1024)
        private String code;
        @NotNull @Pattern(regexp = "[a-zA-Z0-9._~-]{43,128}")
        private String verifier;
    }

    @PostMapping(value = "/users/sso", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultVO<UserInfoDTO> login(@Valid @RequestBody Exchange input, HttpServletRequest request) {
        boolean backstage = "admin".equals(input.client);
        Integer id;
        try {
            id = subject(input, backstage ? admin : blog);
        } catch (RestClientException | NumberFormatException ex) {
            throw new BizException("统一登录授权失败，请重新登录");
        }
        UserAuth user = users.selectById(identities.resolve(issuer, id, backstage));
        if (user == null) throw new BizException("账号不存在");
        UserDetailsDTO principal = details.convertUserDetail(user, request);
        if (!Integer.valueOf(0).equals(principal.getIsDisable())
                || (backstage && !principal.getRoles().contains("admin"))) {
            throw new BizException("账号已禁用或没有访问权限");
        }
        users.updateById(UserAuth.builder().id(user.getId()).lastLoginTime(principal.getLastLoginTime())
                .ipAddress(principal.getIpAddress()).ipSource(principal.getIpSource()).build());
        principal.setPassword(null);
        principal.setAuthSubject(id);
        UserInfoDTO result = BeanCopyUtil.copyObject(principal, UserInfoDTO.class);
        result.setToken(tokens.createToken(principal));
        return ResultVO.ok(result);
    }

    private Integer subject(Exchange input, String callback) {
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", input.client);
        form.add("grant_type", "authorization_code");
        form.add("redirect_uri", callback);
        form.add("code", input.code);
        form.add("code_verifier", input.verifier);
        Map<?, ?> response = http.postForObject(issuer + "/oauth2/token", form, Map.class);
        if (response == null || !(response.get("access_token") instanceof String)) {
            throw new BizException("授权响应无效");
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth((String) response.get("access_token"));
        Map<?, ?> info = http.exchange(issuer + "/userinfo", HttpMethod.GET,
                new HttpEntity<>(headers), Map.class).getBody();
        if (info == null) throw new BizException("身份信息为空");
        Object sub = info.get("sub");
        if (!(sub instanceof String) || !((String) sub).matches("[1-9][0-9]{0,9}")) {
            throw new BizException("身份标识无效");
        }
        return Integer.valueOf((String) sub);
    }
}
