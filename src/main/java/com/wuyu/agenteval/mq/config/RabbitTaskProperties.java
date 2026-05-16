package com.wuyu.agenteval.mq.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.rabbitmq.task")
public class RabbitTaskProperties {

    private String exchange = "agent.task.exchange";

    private String queue = "agent.task.dispatch.queue";

    private String routingKey = "agent.task.created";
}
