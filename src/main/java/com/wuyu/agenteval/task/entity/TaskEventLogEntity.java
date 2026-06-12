package com.wuyu.agenteval.task.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("task_event_log")
public class TaskEventLogEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long taskId;

    private Long userId;

    private String event;

    private String fromStatus;

    private String toStatus;

    private String workerId;

    private String reason;

    private LocalDateTime createdAt;

    @TableLogic
    private Integer deleted;
}
