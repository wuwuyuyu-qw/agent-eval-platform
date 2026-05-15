package com.wuyu.agenteval.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import com.wuyu.agenteval.common.security.AuthUser;
import com.wuyu.agenteval.common.security.UserContext;
import com.wuyu.agenteval.user.entity.UserEntity;
import com.wuyu.agenteval.user.mapper.UserMapper;
import com.wuyu.agenteval.user.service.UserService;
import com.wuyu.agenteval.user.vo.UserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * User service implementation.
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserMapper userMapper;

    @Override
    public List<UserVO> listUsers() {
        return userMapper.selectList(new LambdaQueryWrapper<UserEntity>()
                        .orderByDesc(UserEntity::getId))
                .stream()
                .map(this::toUserVO)
                .toList();
    }

    @Override
    public UserVO getCurrentUser() {
        AuthUser authUser = UserContext.get();
        if (authUser == null || authUser.getUserId() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "user not authenticated");
        }
        UserEntity userEntity = userMapper.selectById(authUser.getUserId());
        if (userEntity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "user does not exist");
        }
        return toUserVO(userEntity);
    }

    private UserVO toUserVO(UserEntity entity) {
        UserVO userVO = new UserVO();
        userVO.setId(entity.getId());
        userVO.setUsername(entity.getUsername());
        userVO.setRole(entity.getRole());
        return userVO;
    }
}
