package com.aurora.module.sso.service.impl;

import com.alibaba.fastjson.JSON;
import com.aurora.module.sso.config.SsoProperties;
import com.aurora.entity.UserAuth;
import com.aurora.entity.UserInfo;
import com.aurora.exception.BizException;
import com.aurora.mapper.RoleMapper;
import com.aurora.mapper.UserAuthMapper;
import com.aurora.mapper.UserInfoMapper;
import com.aurora.model.dto.UserDetailsDTO;
import com.aurora.module.sso.model.SsoAccessTokenDTO;
import com.aurora.module.sso.model.SsoAuthorizationCodeDTO;
import com.aurora.module.sso.model.SsoTokenResultDTO;
import com.aurora.module.sso.model.SsoUserInfoDTO;
import com.aurora.service.RedisService;
import com.aurora.module.sso.service.SsoService;
import com.aurora.util.UserUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.aurora.constant.RedisConstant.SSO_ACCESS_TOKEN_KEY;
import static com.aurora.constant.RedisConstant.SSO_AUTH_CODE_KEY;
import static com.aurora.constant.RedisConstant.SSO_REFRESH_TOKEN_KEY;

@Service
public class SsoServiceImpl implements SsoService {

    private static final String AUTHORIZATION_CODE = "authorization_code";

    private static final String REFRESH_TOKEN = "refresh_token";

    @Autowired
    private SsoProperties ssoProperties;

    @Autowired
    private RedisService redisService;

    @Autowired
    private UserAuthMapper userAuthMapper;

    @Autowired
    private UserInfoMapper userInfoMapper;

    @Autowired
    private RoleMapper roleMapper;

    @Override
    public String buildAuthorizeRedirectUrl(String clientId, String redirectUri, String state, String scope) {
        checkSsoEnabled();
        SsoProperties.ClientProperties client = validateClient(clientId, null);
        validateRedirectUri(client, redirectUri);
        UserDetailsDTO currentUser = getCurrentUser();
        String resolvedScope = resolveScope(scope, client);
        String code = randomToken();
        SsoAuthorizationCodeDTO authorizationCodeDTO = SsoAuthorizationCodeDTO.builder()
                .userAuthId(currentUser.getId())
                .userInfoId(currentUser.getUserInfoId())
                .clientId(clientId)
                .redirectUri(redirectUri)
                .scope(resolvedScope)
                .build();
        redisService.set(SSO_AUTH_CODE_KEY + code, authorizationCodeDTO, ssoProperties.getCodeExpireSeconds());
        return buildRedirectUrl(redirectUri, code, state);
    }

    @Override
    public SsoTokenResultDTO createToken(String grantType, String clientId, String clientSecret, String code, String redirectUri, String refreshToken) {
        checkSsoEnabled();
        SsoProperties.ClientProperties client = validateClient(clientId, clientSecret);
        if (AUTHORIZATION_CODE.equals(grantType)) {
            return createTokenByCode(client, code, redirectUri);
        }
        if (REFRESH_TOKEN.equals(grantType)) {
            return createTokenByRefreshToken(client, refreshToken);
        }
        throw new BizException("暂不支持的grant_type");
    }

    @Override
    public SsoUserInfoDTO getUserInfo(String accessToken) {
        checkSsoEnabled();
        if (!StringUtils.hasText(accessToken)) {
            throw new BizException("access_token不能为空");
        }
        SsoAccessTokenDTO accessTokenDTO = convert(redisService.get(SSO_ACCESS_TOKEN_KEY + accessToken), SsoAccessTokenDTO.class);
        if (Objects.isNull(accessTokenDTO)) {
            throw new BizException("access_token无效或已过期");
        }
        UserAuth userAuth = userAuthMapper.selectById(accessTokenDTO.getUserAuthId());
        if (Objects.isNull(userAuth)) {
            throw new BizException("用户不存在");
        }
        UserInfo userInfo = userInfoMapper.selectById(accessTokenDTO.getUserInfoId());
        if (Objects.isNull(userInfo)) {
            throw new BizException("用户信息不存在");
        }
        List<String> roles = roleMapper.listRolesByUserInfoId(userInfo.getId());
        return SsoUserInfoDTO.builder()
                .userAuthId(userAuth.getId())
                .userInfoId(userInfo.getId())
                .username(userAuth.getUsername())
                .email(userInfo.getEmail())
                .nickname(userInfo.getNickname())
                .avatar(userInfo.getAvatar())
                .roles(roles)
                .scopes(parseScopes(accessTokenDTO.getScope()))
                .build();
    }

    private SsoTokenResultDTO createTokenByCode(SsoProperties.ClientProperties client, String code, String redirectUri) {
        if (!StringUtils.hasText(code)) {
            throw new BizException("code不能为空");
        }
        SsoAuthorizationCodeDTO authorizationCodeDTO = convert(redisService.get(SSO_AUTH_CODE_KEY + code), SsoAuthorizationCodeDTO.class);
        if (Objects.isNull(authorizationCodeDTO)) {
            throw new BizException("code无效或已过期");
        }
        if (!client.getClientId().equals(authorizationCodeDTO.getClientId())) {
            throw new BizException("code与client_id不匹配");
        }
        if (StringUtils.hasText(redirectUri) && !redirectUri.equals(authorizationCodeDTO.getRedirectUri())) {
            throw new BizException("redirect_uri不匹配");
        }
        redisService.del(SSO_AUTH_CODE_KEY + code);
        return issueToken(authorizationCodeDTO.getUserAuthId(), authorizationCodeDTO.getUserInfoId(), client.getClientId(), authorizationCodeDTO.getScope());
    }

    private SsoTokenResultDTO createTokenByRefreshToken(SsoProperties.ClientProperties client, String refreshToken) {
        if (!StringUtils.hasText(refreshToken)) {
            throw new BizException("refresh_token不能为空");
        }
        SsoAccessTokenDTO refreshTokenDTO = convert(redisService.get(SSO_REFRESH_TOKEN_KEY + refreshToken), SsoAccessTokenDTO.class);
        if (Objects.isNull(refreshTokenDTO)) {
            throw new BizException("refresh_token无效或已过期");
        }
        if (!client.getClientId().equals(refreshTokenDTO.getClientId())) {
            throw new BizException("refresh_token与client_id不匹配");
        }
        redisService.del(SSO_REFRESH_TOKEN_KEY + refreshToken);
        return issueToken(refreshTokenDTO.getUserAuthId(), refreshTokenDTO.getUserInfoId(), refreshTokenDTO.getClientId(), refreshTokenDTO.getScope());
    }

    private SsoTokenResultDTO issueToken(Integer userAuthId, Integer userInfoId, String clientId, String scope) {
        String accessToken = randomToken();
        String refreshToken = randomToken();
        SsoAccessTokenDTO accessTokenDTO = SsoAccessTokenDTO.builder()
                .userAuthId(userAuthId)
                .userInfoId(userInfoId)
                .clientId(clientId)
                .scope(scope)
                .build();
        redisService.set(SSO_ACCESS_TOKEN_KEY + accessToken, accessTokenDTO, ssoProperties.getAccessTokenExpireSeconds());
        redisService.set(SSO_REFRESH_TOKEN_KEY + refreshToken, accessTokenDTO, ssoProperties.getRefreshTokenExpireSeconds());
        return SsoTokenResultDTO.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(ssoProperties.getAccessTokenExpireSeconds())
                .refreshToken(refreshToken)
                .scope(scope)
                .build();
    }

    private String buildRedirectUrl(String redirectUri, String code, String state) {
        StringBuilder builder = new StringBuilder(redirectUri);
        builder.append(redirectUri.contains("?") ? "&" : "?")
                .append("code=").append(urlEncode(code));
        if (StringUtils.hasText(state)) {
            builder.append("&state=").append(urlEncode(state));
        }
        return builder.toString();
    }

    private UserDetailsDTO getCurrentUser() {
        if (Objects.isNull(UserUtil.getAuthentication()) || !(UserUtil.getAuthentication().getPrincipal() instanceof UserDetailsDTO)) {
            throw new BizException("未登录，请先登录");
        }
        return (UserDetailsDTO) UserUtil.getAuthentication().getPrincipal();
    }

    private SsoProperties.ClientProperties validateClient(String clientId, String clientSecret) {
        if (!StringUtils.hasText(clientId)) {
            throw new BizException("client_id不能为空");
        }
        List<SsoProperties.ClientProperties> clients = ssoProperties.getClients();
        if (CollectionUtils.isEmpty(clients)) {
            throw new BizException("SSO客户端未配置");
        }
        SsoProperties.ClientProperties client = null;
        for (SsoProperties.ClientProperties item : clients) {
            if (clientId.equals(item.getClientId())) {
                client = item;
                break;
            }
        }
        if (Objects.isNull(client)) {
            throw new BizException("client_id不合法");
        }
        if (StringUtils.hasText(clientSecret) && !clientSecret.equals(client.getClientSecret())) {
            throw new BizException("client_secret错误");
        }
        return client;
    }

    private void validateRedirectUri(SsoProperties.ClientProperties client, String redirectUri) {
        if (!StringUtils.hasText(redirectUri)) {
            throw new BizException("redirect_uri不能为空");
        }
        if (CollectionUtils.isEmpty(client.getRedirectUris()) || !client.getRedirectUris().contains(redirectUri)) {
            throw new BizException("redirect_uri不在白名单中");
        }
    }

    private String resolveScope(String scope, SsoProperties.ClientProperties client) {
        List<String> allowedScopes = client.getScopes();
        if (CollectionUtils.isEmpty(allowedScopes)) {
            throw new BizException("客户端scope未配置");
        }
        if (!StringUtils.hasText(scope)) {
            return String.join(" ", allowedScopes);
        }
        List<String> requestScopes = Arrays.stream(scope.split(" "))
                .filter(StringUtils::hasText)
                .collect(Collectors.toList());
        if (requestScopes.isEmpty()) {
            throw new BizException("scope参数非法");
        }
        for (String requestScope : requestScopes) {
            if (!allowedScopes.contains(requestScope)) {
                throw new BizException("scope超出客户端授权范围");
            }
        }
        return String.join(" ", requestScopes);
    }

    private void checkSsoEnabled() {
        if (!Boolean.TRUE.equals(ssoProperties.getEnabled())) {
            throw new BizException("SSO功能未开启");
        }
    }

    private String randomToken() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new BizException("URL编码失败");
        }
    }

    private List<String> parseScopes(String scope) {
        if (!StringUtils.hasText(scope)) {
            return new ArrayList<>();
        }
        return Arrays.stream(scope.split(" "))
                .filter(StringUtils::hasText)
                .collect(Collectors.toList());
    }

    private <T> T convert(Object value, Class<T> clazz) {
        if (Objects.isNull(value)) {
            return null;
        }
        if (clazz.isInstance(value)) {
            return clazz.cast(value);
        }
        return JSON.parseObject(JSON.toJSONString(value), clazz);
    }
}
