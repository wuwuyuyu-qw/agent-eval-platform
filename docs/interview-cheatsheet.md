# 面试速记（Phase 13）

## 1) 1 分钟项目介绍

我做的是一个 Coding Agent 平台后端，核心是把“用户请求 -> 异步任务 -> Worker 执行 -> 日志推送 -> 报告统计”做成可工程化闭环。  
平台层用 Java（认证、任务状态机、Outbox、MQ、租约、限流），能力层对接 Python coding-agent。  
关键是保证可靠性：提交幂等、消息一致性、抢占互斥、宕机恢复，以及 exitCode 之外的语义失败识别。  
最后用 Redis 限流和 JMeter 压测形成交付级方案。  

## 2) 3 分钟项目介绍

1. 认证层：JWT + BCrypt，所有任务接口按用户隔离。  
2. 任务层：`requestId` 幂等，避免重复创建。  
3. 一致性层：Outbox 同事务落库，Dispatcher 异步投递 RabbitMQ。  
4. 执行层：Worker 消费消息后用 DB 条件更新抢占任务，写租约和心跳，防重复执行。  
5. 可观测层：task_log + SSE 实时推送，能看执行过程。  
6. 结果层：task_report + metrics 聚合。  
7. 稳定性层：语义失败识别（circuit_break 判失败）+ Redis 限流 + JMeter 压测。  

## 3) 架构图讲解口径

- 先画主链路：`Auth -> Task -> Outbox -> MQ -> Worker -> AgentExecutor -> Log/SSE -> Report`。  
- 再讲可靠性：幂等、事务消息、抢占、租约恢复。  
- 最后讲风控：语义识别 + 限流 + 压测。  

## 4) 高频问题与口语化回答

### 为什么用 requestId 幂等？
因为创建任务是可重试接口，网络抖动或前端重试会重复请求。`userId + requestId` 可以保证同一业务请求只落一条任务。

### 为什么用 Outbox？
避免“任务写库成功但 MQ 发送失败”导致任务丢失。Outbox 先落库，后续可重试投递，实现最终一致性。

### MQ 投递失败怎么办？
Outbox 有重试次数、下次重试时间和失败状态，失败不会丢消息，会被后续扫描继续投递或标记失败。

### Worker 如何避免重复执行？
核心是数据库条件更新抢占：`where id=? and status=QUEUED`，只有一个 Worker 能从 QUEUED 改到 RUNNING。

### Worker 宕机怎么办？
有 `lease_until` 和心跳；超时后恢复任务，按尝试次数回 QUEUED 或 TIMEOUT，避免长期卡死。

### 为什么需要租约？
租约是“执行所有权”时效机制，没有租约就无法自动识别 Worker 失联。

### SSE 怎么做？
用 `SseEmitter` 按 `taskId + userId` 维护订阅关系；写 task_log 时同步推送给订阅者。

### Docker 沙盒有什么风险？
比本地进程安全，但不是绝对安全。还要结合只读挂载、网络隔离、资源限制、最小权限等策略。

### 为什么避免 Docker-in-Docker？
真实 coding-agent 可能内部还要调 Docker。外层再套 Docker 会让挂载、权限、网络复杂度和故障率上升。

### 为什么 exitCode=0 不等于业务成功？
Agent 可能正常退出但输出 `circuit_break`。所以要做 stdout/stderr 语义识别，避免误判 SUCCESS。

### Redis 限流怎么做？
用 AOP + 注解，在入口方法拦截；Redis Lua 原子执行 `INCR + EXPIRE`，超限返回 429。

### JMeter 怎么压测？
先用低压 smoke 验证链路，再做 rate-limit 场景观察 429 比例；用 Non-GUI 导出 JTL + HTML 报告。

## 5) 术语建议（面试表达更专业）

- “幂等键设计（Idempotency Key）”  
- “本地消息表（Transactional Outbox）”  
- “条件更新抢占（DB-based Claim）”  
- “租约续约与过期回收（Lease & Recovery）”
- “执行态可观测（Execution Observability）”  
- “语义级结果判定（Semantic Result Detection）”  
- “固定窗口限流（Fixed Window Rate Limiting）”  
