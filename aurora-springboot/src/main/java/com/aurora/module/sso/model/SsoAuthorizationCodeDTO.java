package com.aurora.module.sso.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SsoAuthorizationCodeDTO {

    private Integer userAuthId;

    private Integer userInfoId;

    private String clientId;

    private String redirectUri;

    private String scope;

}
