package com.wuyu.agenteval.mq.config;

import com.wuyu.agenteval.mq.constant.RabbitMqConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@RequiredArgsConstructor
public class RabbitMqConfig {

    private final RabbitTaskProperties rabbitTaskProperties;

    @Bean(name = RabbitMqConstants.TASK_EXCHANGE_BEAN)
    public DirectExchange taskExchange() {
        return new DirectExchange(rabbitTaskProperties.getExchange(), true, false);
    }

    @Bean(name = RabbitMqConstants.TASK_QUEUE_BEAN)
    public Queue taskDispatchQueue() {
        return new Queue(rabbitTaskProperties.getQueue(), true);
    }

    @Bean(name = RabbitMqConstants.TASK_BINDING_BEAN)
    public Binding taskDispatchBinding(DirectExchange taskExchange, Queue taskDispatchQueue) {
        return BindingBuilder.bind(taskDispatchQueue)
                .to(taskExchange)
                .with(rabbitTaskProperties.getRoutingKey());
    }
}
