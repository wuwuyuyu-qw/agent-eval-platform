package com.wuyu.agenteval.user.service;

import com.wuyu.agenteval.user.vo.UserVO;

import java.util.List;

public interface UserService {

    /**
     * Query user list.
     */
    List<UserVO> listUsers();

    /**
     * Get current authenticated user information.
     */
    UserVO getCurrentUser();
}
