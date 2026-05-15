package com.wuyu.agenteval.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * User registration request parameters.
 */
@Data
public class RegisterDTO {

    @NotBlank(message = "username cannot be blank")
    @Size(max = 64, message = "username length cannot exceed 64")
    private String username;

    @NotBlank(message = "password cannot be blank")
    @Size(min = 6, max = 128, message = "password length must be 6-128")
    private String password;
}
