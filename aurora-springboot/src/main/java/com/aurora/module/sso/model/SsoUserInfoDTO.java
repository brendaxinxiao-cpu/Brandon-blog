package com.aurora.module.sso.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SsoUserInfoDTO {

    private Integer userAuthId;

    private Integer userInfoId;

    private String username;

    private String email;

    private String nickname;

    private String avatar;

    private List<String> roles;

    private List<String> scopes;

}
