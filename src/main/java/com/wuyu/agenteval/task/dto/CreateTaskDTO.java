package com.wuyu.agenteval.task.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class CreateTaskDTO {

    @NotNull(message = "userId cannot be null")
    private Long userId;

    @NotBlank(message = "requestId cannot be blank")
    private String requestId;

    @NotBlank(message = "repoUrl cannot be blank")
    private String repoUrl;

    @NotBlank(message = "branchName cannot be blank")
    private String branchName;

    @NotBlank(message = "taskType cannot be blank")
    private String taskType;
}
