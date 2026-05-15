package com.wuyu.agenteval.user.controller;

import com.wuyu.agenteval.common.result.Result;
import com.wuyu.agenteval.user.dto.LoginDTO;
import com.wuyu.agenteval.user.dto.RegisterDTO;
import com.wuyu.agenteval.user.service.AuthService;
import com.wuyu.agenteval.user.vo.LoginVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication APIs for user registration and login.
 */
@Tag(name = "Auth", description = "User authentication APIs")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "User register", description = "Registers user and returns JWT login state.")
    @PostMapping("/register")
    public Result<LoginVO> register(@Valid @RequestBody RegisterDTO registerDTO) {
        return Result.success(authService.register(registerDTO));
    }

    @Operation(summary = "User login", description = "Logs in with username and password, then returns JWT.")
    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody LoginDTO loginDTO) {
        return Result.success(authService.login(loginDTO));
    }
}
