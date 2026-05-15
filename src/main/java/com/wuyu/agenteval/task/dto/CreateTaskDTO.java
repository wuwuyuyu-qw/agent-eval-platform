package com.wuyu.agenteval.task.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateTaskDTO {

    @NotBlank(message = "requestId cannot be blank")
    @Size(max = 64, message = "requestId length must be <= 64")
    private String requestId;

    @NotBlank(message = "repoUrl cannot be blank")
    @Size(max = 512, message = "repoUrl length must be <= 512")
    private String repoUrl;

    @Size(max = 128, message = "branchName length must be <= 128")
    private String branchName;

    @Size(max = 64, message = "taskType length must be <= 64")
    private String taskType;
}
