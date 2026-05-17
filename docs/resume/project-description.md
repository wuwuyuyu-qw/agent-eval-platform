# Agent Eval Platform（简历沉淀）

## 1) 简历版项目描述（4-6 条）

- 设计并实现 Java 17 + Spring Boot 的异步任务平台，覆盖认证鉴权、任务编排、日志推送、报告统计全链路。  
- 基于 `userId + requestId` 唯一约束实现幂等提交，结合数据库兜底与并发冲突回查，避免重复任务。  
- 落地 Outbox 事务消息（任务与消息同事务写库）+ RabbitMQ 异步分发，解决“DB 成功 / MQ 失败”一致性问题。  
- 实现 Worker 抢占与租约机制（`QUEUED -> RUNNING` 条件更新、心跳续约、过期恢复），降低重复执行与僵尸任务风险。  
- 打通 task_log + SSE 实时推送，支持历史日志回放与执行态可观测。  
- 接入真实 Python coding-agent，并增加“业务语义识别”能力，避免仅凭 exitCode 误判成功；新增 Redis 限流与 JMeter 压测基线。  

## 2) STAR 版本

### S（Situation）
公司/团队需要一个可工程化的 Coding Agent 平台，要求具备任务异步执行、可靠分发、状态可追踪、失败可恢复。

### T（Task）
在不改动 Python coding-agent 源码前提下，完成 Java 平台层能力建设，并保证任务执行链路稳定、可观测、可扩展。

### A（Action）
- 先完成 JWT + BCrypt + UserContext 的认证基线。  
- 引入任务状态机与 requestId 幂等。  
- 用 Outbox + RabbitMQ 解耦提交与执行。  
- 实现 Worker 抢占 + 租约 + 心跳 + 过期恢复。  
- 增加 task_log + SSE + task_report + metrics。  
- 对接真实 coding-agent（local-process），并做语义失败识别。  
- 增加 Redis AOP 限流与 JMeter 压测脚本。  

### R（Result）
- 建立从任务创建到执行、日志、报告、统计的完整闭环。  
- 解决了重复执行、任务卡死、消息一致性、误判成功等关键工程问题。  
- 提供可复用的压测与限流方案，具备线上化演进基础。  

## 3) 技术亮点清单

- JWT 认证 + ThreadLocal UserContext  
- requestId 幂等（唯一索引 + 并发冲突回查）  
- Outbox 事务消息模式  
- RabbitMQ 异步分发  
- Worker 抢占 + 租约 + 心跳 + 过期补偿  
- SSE 实时日志推送  
- Docker 沙盒执行（fake 验证）  
- 真实 coding-agent 接入（local-process）  
- Agent 语义失败识别（circuit_break / pass=false）  
- Redis 分布式限流（Lua 固定窗口）  
- JMeter 冒烟与限流压测脚本  

## 4) 1 分钟自我介绍版

我做了一个 Agent Eval Platform，核心是把 Coding Agent 的“能力层”和“平台层”解耦。平台层用 Java 实现用户认证、任务状态机、事务消息、异步调度、日志推送和报告统计；能力层沿用 Python coding-agent。  
为了保证可靠性，我用了 Outbox + RabbitMQ，Worker 侧用了数据库条件更新做抢占、租约心跳和过期恢复，避免重复执行和任务卡死。  
在真实接入时，我发现 exitCode 不能代表业务成功，所以增加了语义识别，遇到 `circuit_break` 会标记 FAILED。最后补了 Redis 限流和 JMeter 压测脚本，形成了可上线演进的工程化闭环。  

## 5) 高频追问与回答

### Q1：为什么用 Outbox？
因为“业务入库成功但 MQ 发送失败”会导致任务丢失。Outbox 把任务数据和待发送消息放到同一事务里，保证最终可投递。

### Q2：如何保证任务不重复执行？
提交侧用 `userId + requestId` 幂等；执行侧用 `where id=? and status=QUEUED` 原子更新抢占，只允许一个 Worker 抢占成功。

### Q3：Worker 宕机怎么办？
有 `lease_until` + `heartbeat_at`。超时任务会被恢复逻辑扫描，按尝试次数回到 QUEUED 或 TIMEOUT。

### Q4：为什么要租约？
防止任务永久卡在 RUNNING，提供自动回收与重试机会。

### Q5：为什么避免 Docker-in-Docker？
真实 coding-agent 自己内部就可能调 Docker。外层再套一层 Docker 会让挂载、权限和网络复杂度显著上升。

### Q6：为什么要语义失败识别？
exitCode=0 不代表业务成功。coding-agent 输出 `circuit_break` 时如果仍标 SUCCESS，会污染任务状态与报告统计。

### Q7：Redis 限流怎么做？
固定窗口 + Lua（`INCR + EXPIRE` 原子化），AOP 注解拦截控制器，超限抛业务异常并返回 HTTP 429。

### Q8：JMeter 怎么压测？
提供 smoke/rate-limit 两套 `.jmx`，使用 Non-GUI 模式输出 `.jtl` 和 HTML 报告，先做低压稳定性验证再逐步提压。

### Q9：项目最大难点是什么？
多阶段异步链路下的一致性与状态正确性：DB、MQ、Worker、Agent 结果、报告统计必须保证因果一致。

### Q10：如果线上化还要补什么？
- 限流策略升级为滑动窗口/令牌桶  
- 手动 ACK + 死信队列  
- 更严格的执行隔离（seccomp/cap-drop/只读 rootfs）  
- 可观测体系（Prometheus + Trace + 告警）  
- 自动化回归测试与容量压测基线  
