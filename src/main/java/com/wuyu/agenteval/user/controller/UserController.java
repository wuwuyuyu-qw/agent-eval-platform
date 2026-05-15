package com.wuyu.agenteval.user.controller;

import com.wuyu.agenteval.common.result.Result;
import com.wuyu.agenteval.user.service.UserService;
import com.wuyu.agenteval.user.vo.UserVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * User information APIs.
 */
@Tag(name = "User", description = "User profile APIs")
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(summary = "List users", description = "Returns platform user list (authentication required).")
    @GetMapping
    public Result<List<UserVO>> listUsers() {
        return Result.success(userService.listUsers());
    }

    @Operation(summary = "Current user", description = "Returns current user based on JWT.")
    @GetMapping("/me")
    public Result<UserVO> currentUser() {
        return Result.success(userService.getCurrentUser());
    }
}
