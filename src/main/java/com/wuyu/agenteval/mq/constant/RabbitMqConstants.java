package com.wuyu.agenteval.mq.constant;

public final class RabbitMqConstants {

    public static final String TASK_EXCHANGE_BEAN = "agentTaskExchange";
    public static final String TASK_QUEUE_BEAN = "agentTaskDispatchQueue";
    public static final String TASK_BINDING_BEAN = "agentTaskDispatchBinding";

    private RabbitMqConstants() {
    }
}
