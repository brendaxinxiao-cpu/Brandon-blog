package com.aurora.controller;

import com.aurora.module.sso.model.SsoTokenResultDTO;
import com.aurora.module.sso.model.SsoUserInfoDTO;
import com.aurora.model.vo.ResultVO;
import com.aurora.module.sso.service.SsoService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

@Api(tags = "自定义SSO模块")
@RestController
public class SsoController {

    @Autowired
    private SsoService ssoService;

    @ApiOperation("授权码申请")
    @GetMapping("/sso/authorize")
    public void authorize(@RequestParam("client_id") String clientId,
                          @RequestParam("redirect_uri") String redirectUri,
                          @RequestParam(value = "state", required = false) String state,
                          @RequestParam(value = "scope", required = false) String scope,
                          HttpServletResponse response) throws IOException {
        String redirectUrl = ssoService.buildAuthorizeRedirectUrl(clientId, redirectUri, state, scope);
        response.sendRedirect(redirectUrl);
    }

    @ApiOperation("授权码换取令牌/刷新令牌")
    @PostMapping("/sso/token")
    public ResultVO<SsoTokenResultDTO> token(@RequestParam("grant_type") String grantType,
                                             @RequestParam("client_id") String clientId,
                                             @RequestParam("client_secret") String clientSecret,
                                             @RequestParam(value = "code", required = false) String code,
                                             @RequestParam(value = "redirect_uri", required = false) String redirectUri,
                                             @RequestParam(value = "refresh_token", required = false) String refreshToken) {
        return ResultVO.ok(ssoService.createToken(grantType, clientId, clientSecret, code, redirectUri, refreshToken));
    }

    @ApiOperation("获取SSO用户信息")
    @GetMapping("/sso/userinfo")
    public ResultVO<SsoUserInfoDTO> userInfo(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @RequestParam(value = "access_token", required = false) String accessToken) {
        return ResultVO.ok(ssoService.getUserInfo(resolveAccessToken(authorization, accessToken)));
    }

    private String resolveAccessToken(String authorization, String accessToken) {
        if (StringUtils.hasText(accessToken)) {
            return accessToken;
        }
        if (!StringUtils.hasText(authorization)) {
            return null;
        }
        if (authorization.startsWith("Bearer ")) {
            return authorization.substring(7);
        }
        return authorization;
    }
}
