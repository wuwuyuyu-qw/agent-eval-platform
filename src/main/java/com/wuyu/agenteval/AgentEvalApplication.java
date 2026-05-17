package com.wuyu.agenteval;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@MapperScan({
        "com.wuyu.agenteval.user.mapper",
        "com.wuyu.agenteval.task.mapper",
        "com.wuyu.agenteval.outbox.mapper",
        "com.wuyu.agenteval.log.mapper",
        "com.wuyu.agenteval.report.mapper"
})
public class AgentEvalApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgentEvalApplication.class, args);
    }
}
