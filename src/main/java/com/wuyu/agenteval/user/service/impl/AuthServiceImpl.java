package com.wuyu.agenteval.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import com.wuyu.agenteval.common.security.AuthUser;
import com.wuyu.agenteval.common.security.JwtTokenService;
import com.wuyu.agenteval.common.security.PasswordHashUtil;
import com.wuyu.agenteval.user.dto.LoginDTO;
import com.wuyu.agenteval.user.dto.RegisterDTO;
import com.wuyu.agenteval.user.entity.UserEntity;
import com.wuyu.agenteval.user.mapper.UserMapper;
import com.wuyu.agenteval.user.service.AuthService;
import com.wuyu.agenteval.user.vo.LoginVO;
import com.wuyu.agenteval.user.vo.UserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Authentication service implementation for registration, credential checks, and JWT issuing.
 */
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private static final String DEFAULT_USER_ROLE = "USER";

    private final UserMapper userMapper;
    private final JwtTokenService jwtTokenService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginVO register(RegisterDTO registerDTO) {
        String username = normalizeUsername(registerDTO.getUsername());
        UserEntity existed = findByUsername(username);
        if (existed != null) {
            throw new BusinessException(ErrorCode.USER_ALREADY_EXISTS);
        }

        UserEntity userEntity = new UserEntity();
        userEntity.setUsername(username);
        userEntity.setPasswordHash(PasswordHashUtil.hash(registerDTO.getPassword()));
        userEntity.setRole(DEFAULT_USER_ROLE);
        try {
            userMapper.insert(userEntity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.USER_ALREADY_EXISTS);
        }
        return buildLoginVO(userEntity);
    }

    @Override
    public LoginVO login(LoginDTO loginDTO) {
        String username = normalizeUsername(loginDTO.getUsername());
        UserEntity userEntity = findByUsername(username);
        if (userEntity == null || !PasswordHashUtil.matches(loginDTO.getPassword(), userEntity.getPasswordHash())) {
            throw new BusinessException(ErrorCode.LOGIN_FAILED);
        }
        return buildLoginVO(userEntity);
    }

    private UserEntity findByUsername(String username) {
        return userMapper.selectOne(new LambdaQueryWrapper<UserEntity>()
                .eq(UserEntity::getUsername, username)
                .last("LIMIT 1"));
    }

    private LoginVO buildLoginVO(UserEntity userEntity) {
        AuthUser authUser = AuthUser.builder()
                .userId(userEntity.getId())
                .username(userEntity.getUsername())
                .role(userEntity.getRole())
                .build();
        String token = jwtTokenService.generateToken(authUser);

        UserVO userVO = new UserVO();
        userVO.setId(userEntity.getId());
        userVO.setUsername(userEntity.getUsername());
        userVO.setRole(userEntity.getRole());

        return LoginVO.builder()
                .accessToken(token)
                .tokenType("Bearer")
                .expireSeconds(jwtTokenService.getExpireSeconds())
                .user(userVO)
                .build();
    }

    private String normalizeUsername(String username) {
        if (!StringUtils.hasText(username)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "username cannot be blank");
        }
        return username.trim();
    }
}
