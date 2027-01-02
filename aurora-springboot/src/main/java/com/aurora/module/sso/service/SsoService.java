package com.aurora.module.sso.service;

import com.aurora.module.sso.model.SsoTokenResultDTO;
import com.aurora.module.sso.model.SsoUserInfoDTO;

public interface SsoService {

    String buildAuthorizeRedirectUrl(String clientId, String redirectUri, String state, String scope);

    SsoTokenResultDTO createToken(String grantType, String clientId, String clientSecret, String code, String redirectUri, String refreshToken);

    SsoUserInfoDTO getUserInfo(String accessToken);

}
