# 架构说明（Phase 13）

## 1. 总体架构（ASCII）

```text
+-------------+      +-----------------+      +------------------+
|   Client    | ---> | Spring Boot API | ---> | MySQL (业务数据) |
+-------------+      +-----------------+      +------------------+
        |                     |                         |
        |                     |                         +--> user
        |                     |                         +--> agent_task
        |                     |                         +--> outbox_message
        |                     |                         +--> task_log
        |                     |                         +--> task_report
        |                     |
        |                     +--> Redis (限流计数)
        |                     +--> RabbitMQ (异步分发)
        |
        +<---- SSE (/api/tasks/{taskId}/logs/stream) ---- task_log push
```

## 2. 任务创建链路

1. 客户端调用 `POST /api/tasks`。  
2. 按 `userId + requestId` 做幂等检查。  
3. 新任务落库：`agent_task`（初始 `WAITING_DISPATCH`）。  
4. 同事务写 `outbox_message`（`PENDING`）。  
5. 返回任务信息。  

## 3. Outbox 投递链路

1. Dispatcher 扫描 `outbox_message` 中可投递 `PENDING`。  
2. 投递 RabbitMQ `agent.task.exchange` / `agent.task.created`。  
3. 成功：`outbox_message -> SENT`，任务 `WAITING_DISPATCH -> QUEUED`。  
4. 失败：重试计数 + 下次重试时间；超过上限后 `FAILED`。  

## 4. Worker 抢占链路

1. Worker 消费 `agent.task.dispatch.queue`。  
2. 通过条件更新抢占：`where id=? and status=QUEUED`。  
3. 抢占成功：`QUEUED -> RUNNING`，写 `worker_id / lease_until / heartbeat_at / attempt_count`。  
4. 抢占失败：可能已被取消、已被其他 Worker 抢占或状态不匹配。  

## 5. Agent 执行链路

1. Worker 在 `RUNNING` 状态触发 `AgentExecutor`。  
2. 支持 `local-process` 与 `docker` 两种模式。  
3. `stdout/stderr` 逐行写 `task_log`，并可被 SSE 实时推送。  
4. 执行结果判定：
   - timeout -> `TIMEOUT`
   - exitCode != 0 -> `FAILED`
   - exitCode == 0 + 语义失败信号 -> `FAILED`
   - 其他 -> `SUCCESS`

## 6. 日志 / SSE 链路

1. 关键节点写 `task_log`（创建、入队、抢占、执行输出、终态）。  
2. `GET /api/tasks/{taskId}/logs` 提供历史日志。  
3. `GET /api/tasks/{taskId}/logs/stream` 提供实时 SSE 推送。  

## 7. 报告 / 指标链路

1. 任务终态后生成 `task_report`（自动生成 + 查询时懒生成）。  
2. `GET /api/tasks/{taskId}/report` 查询任务报告。  
3. `GET /api/tasks/metrics/summary` 查询当前用户指标聚合。  

## 8. 限流链路（Phase 12）

1. Controller 方法标注 `@RateLimit`。  
2. AOP 切面拦截并生成限流 key。  
3. Redis Lua 原子执行 `INCR + EXPIRE`。  
4. 超限抛 `RATE_LIMIT_EXCEEDED`，返回 HTTP 429 + 统一 `Result`。  

## 9. 关键数据表说明

- `user`：用户基础信息、密码哈希（BCrypt）。  
- `agent_task`：任务主表、状态机、worker/租约字段。  
- `outbox_message`：本地消息表，用于 DB 与 MQ 最终一致性。  
- `task_log`：任务日志事件，支持历史查询与 SSE。  
- `task_report`：任务报告与日志统计聚合结果。  
