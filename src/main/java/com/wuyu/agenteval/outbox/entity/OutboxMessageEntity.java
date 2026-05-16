package com.wuyu.agenteval.outbox.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("outbox_message")
public class OutboxMessageEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String messageId;

    private String aggregateType;

    private Long aggregateId;

    private String eventType;

    private String payload;

    private String status;

    private Integer retryCount;

    private Integer maxRetry;

    private LocalDateTime nextRetryAt;

    private LocalDateTime sentAt;

    private String errorMessage;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
