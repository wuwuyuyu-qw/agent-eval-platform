package com.wuyu.agenteval.user.service;

import com.wuyu.agenteval.user.dto.LoginDTO;
import com.wuyu.agenteval.user.dto.RegisterDTO;
import com.wuyu.agenteval.user.vo.LoginVO;

/**
 * Authentication service for registration, login, and token issuing.
 */
public interface AuthService {

    /**
     * User login.
     */
    LoginVO login(LoginDTO loginDTO);

    /**
     * User registration with immediate login state response.
     */
    LoginVO register(RegisterDTO registerDTO);
}
