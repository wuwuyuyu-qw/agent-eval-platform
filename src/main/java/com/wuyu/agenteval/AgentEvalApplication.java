package com.wuyu.agenteval;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan({
        "com.wuyu.agenteval.user.mapper",
        "com.wuyu.agenteval.task.mapper",
        "com.wuyu.agenteval.outbox.mapper"
})
public class AgentEvalApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgentEvalApplication.class, args);
    }
}
