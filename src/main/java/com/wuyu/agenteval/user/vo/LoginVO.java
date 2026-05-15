package com.wuyu.agenteval.user.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Login success response payload.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginVO {
    private String accessToken;
    private String tokenType;
    private Long expireSeconds;
    private UserVO user;
}
