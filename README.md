# agent-eval-platform

`agent-eval-platform` 是面向 Coding Agent 的异步任务执行与评测平台（Java 后端）。

## 1. 项目简介

- Python 项目（能力层）：`S:\coding_agent` / [coding-agent-oss](https://github.com/wuwuyuyu-qw/coding-agent-oss)  
- Java 项目（平台层）：当前仓库 `S:\agent-eval-platform`  
- 平台层负责：认证、任务编排、异步分发、执行调度、日志推送、报告统计、限流防护  
- 能力层负责：代码修复与执行策略（由 Python coding-agent 提供）  

> 约束：本项目不会修改 `S:\coding_agent` 源码。

## 2. 技术栈

- Java 17
- Spring Boot 3
- Maven
- MyBatis-Plus
- MySQL
- Redis
- RabbitMQ
- Docker
- JWT
- BCrypt
- SSE
- JMeter

## 3. 总体架构

```text
Auth -> Task -> Outbox -> RabbitMQ -> Worker -> AgentExecutor -> task_log/SSE -> task_report/metrics
```

详细说明见：[docs/architecture.md](S:/agent-eval-platform/docs/architecture.md)

## 4. 核心链路

1. 用户登录获取 JWT。  
2. 创建任务（requestId 幂等）。  
3. `agent_task` 与 `outbox_message` 同事务入库。  
4. Dispatcher 扫描 Outbox 并投递 RabbitMQ。  
5. Worker 抢占 `QUEUED` 任务，进入 `RUNNING`。  
6. 调用 AgentExecutor（local-process 或 docker fake）。  
7. 写 `task_log` 并通过 SSE 推送。  
8. 任务终态后生成 `task_report`，并可做 `metrics` 聚合。  

## 5. 功能模块

- 认证：注册 / 登录 / JWT 鉴权 / BCrypt 存储  
- 任务：创建 / 查询 / 分页 / 取消 / 状态机  
- 一致性：Outbox 本地消息 + 重试  
- 分发：RabbitMQ 异步任务投递  
- 执行：Worker 抢占 + 租约 + 心跳 + 过期恢复  
- 对接：真实 `S:\coding_agent` local-process 调用  
- 语义识别：exitCode=0 但业务失败可识别为 FAILED  
- 日志：task_log + SSE  
- 报告：task_report + metrics  
- 稳定性：Redis 限流 + JMeter 压测脚本  

## 6. 阶段能力总览（Phase 1 ~ Phase 13）

- Phase 1：项目骨架、统一返回、全局异常  
- Phase 2：注册 / 登录 / JWT / BCrypt / UserContext  
- Phase 3：任务创建、requestId 幂等、详情、分页、取消、基础状态机  
- Phase 4：Outbox 本地消息表（任务与消息同事务）  
- Phase 5：RabbitMQ 异步分发  
- Phase 6：Worker 抢占 + 租约机制  
- Phase 7：任务日志 + SSE  
- Phase 8：local-process fake Agent  
- Phase 9：Docker fake Agent 沙盒执行  
- Phase 10：task_report + metrics  
- Phase 11：真实调用 `S:\coding_agent`  
- Phase 11.5：Agent 业务语义失败识别  
- Phase 12：Redis 限流 + JMeter 压测 + 简历沉淀  
- Phase 13：最终收尾与交付整理（脚本化验收、文档归档、工程清理）  

## 7. 本地环境准备

### 7.1 基础依赖

- MySQL（默认 3306）
- RabbitMQ（默认 5672，管理台 15672）
- Docker Desktop
- Redis（默认 6379）
- Python coding-agent 环境（`S:\coding_agent\.venv`）

### 7.2 Redis（推荐 Docker 启动）

```powershell
docker run -d --name agent-eval-redis -p 6379:6379 redis:7
docker exec -it agent-eval-redis redis-cli ping
```

## 8. 数据库初始化

- 新库初始化：`docs/sql/init.sql`  
- 增量迁移脚本：`docs/sql/phase*.sql`  

## 9. 启动方式

### 9.1 安全开发模式（默认推荐）

```powershell
.\scripts\start-dev.ps1
```

等价参数：
- `agent.execution.enabled=false`
- `outbox.dispatcher.enabled=false`
- `worker.enabled=false`

### 9.2 fake agent 模式（local-process）

```powershell
.\scripts\start-fake-agent.ps1 success
.\scripts\start-fake-agent.ps1 fail
.\scripts\start-fake-agent.ps1 timeout
```

### 9.3 Docker fake 模式（Phase 9 回归）

```powershell
$env:AGENT_DOCKER_COMMAND_TEMPLATE = "{python} /workspace/docs/scripts/fake_agent_success.py"
mvn spring-boot:run "-Dspring-boot.run.arguments=--outbox.dispatcher.enabled=true --worker.enabled=true --agent.execution.enabled=true --agent.execution.mode=docker --agent.docker.network=none"
```

### 9.4 real coding-agent 模式（Phase 11）

```powershell
.\scripts\start-real-agent.ps1
```

需要先设置：

```powershell
$env:OPENAI_API_KEY="your-key"
# 可选
$env:OPENAI_BASE_URL="https://api.deepseek.com"
```

## 10. 常用接口

- `POST /api/auth/register`
- `POST /api/auth/login`
- `GET /api/users/me`
- `POST /api/tasks`
- `GET /api/tasks/{id}`
- `GET /api/tasks`
- `POST /api/tasks/{id}/cancel`
- `GET /api/tasks/{taskId}/logs`
- `GET /api/tasks/{taskId}/logs/stream`
- `GET /api/tasks/{taskId}/report`
- `GET /api/tasks/metrics/summary`

## 11. SSE 日志调试

```powershell
curl.exe -N -H "Authorization: Bearer <token>" "http://127.0.0.1:8080/api/tasks/<taskId>/logs/stream"
```

## 12. Report / Metrics 查询

```powershell
Invoke-RestMethod -Method Get -Headers @{Authorization="Bearer <token>"} "http://127.0.0.1:8080/api/tasks/<taskId>/report"
Invoke-RestMethod -Method Get -Headers @{Authorization="Bearer <token>"} "http://127.0.0.1:8080/api/tasks/metrics/summary"
```

## 13. Redis 限流测试

```powershell
.\scripts\run-rate-limit-check.ps1
```

当前规则（可配置）：
- 登录：10 次 / 60 秒（IP）
- 注册：5 次 / 60 秒（IP）
- 创建任务：10 次 / 60 秒（USER_OR_IP）
- 日志/报告/列表/metrics：按 USER 维度限流

超限返回：
- HTTP 429
- `RATE_LIMIT_EXCEEDED`

## 14. JMeter 压测

说明文档：  
- [docs/jmeter/README.md](S:/agent-eval-platform/docs/jmeter/README.md)

脚本文件：  
- `docs/jmeter/agent-eval-platform-smoke.jmx`
- `docs/jmeter/agent-eval-platform-rate-limit.jmx`

Non-GUI 示例：

```powershell
jmeter -n -t S:\agent-eval-platform\docs\jmeter\agent-eval-platform-smoke.jmx -l S:\agent-eval-platform\docs\jmeter\results\smoke.jtl -e -o S:\agent-eval-platform\docs\jmeter\reports\smoke
jmeter -n -t S:\agent-eval-platform\docs\jmeter\agent-eval-platform-rate-limit.jmx -l S:\agent-eval-platform\docs\jmeter\results\rate-limit.jtl -e -o S:\agent-eval-platform\docs\jmeter\reports\rate-limit
```

## 15. 常见问题

- Q: 为什么任务可能 exitCode=0 但仍失败？  
  A: Agent 业务结果可能是 `circuit_break`，已通过语义识别转为 FAILED。  

- Q: 为什么真实调用优先 local-process？  
  A: 避免 Docker-in-Docker；coding-agent 可能内部自行调用 Docker sandbox。  

- Q: Redis 挂了会不会全站不可用？  
  A: 默认 `app.rate-limit.fail-open=true`，Redis 不可用时放行并记录告警。  

## 16. 安全边界

- 不提交真实 API Key。  
- `agent.execution.enabled` 默认 `false`。  
- fake 脚本用于链路验证，不代表生产隔离策略。  
- Docker 提升隔离但非绝对安全，生产仍需额外硬化策略。  

## 17. 后续优化方向

- 监控与告警（Prometheus / Grafana / Tracing）  
- 限流策略升级（滑动窗口/令牌桶）  
- MQ 手动 ACK + 死信队列  
- 执行隔离增强（seccomp / 只读 rootfs / 更细粒度权限）  

---

## 交付脚本与文档索引

- 环境检查：`scripts/check-env.ps1`  
- 安全启动：`scripts/start-dev.ps1`  
- fake 执行：`scripts/start-fake-agent.ps1`  
- real 执行：`scripts/start-real-agent.ps1`  
- API 冒烟：`scripts/run-smoke-api.ps1`  
- 限流验证：`scripts/run-rate-limit-check.ps1`  
- 架构说明：[docs/architecture.md](S:/agent-eval-platform/docs/architecture.md)  
- 最终验收清单：[docs/testing-checklist.md](S:/agent-eval-platform/docs/testing-checklist.md)  
- 面试速记：[docs/interview-cheatsheet.md](S:/agent-eval-platform/docs/interview-cheatsheet.md)  
- 简历沉淀：[docs/resume/project-description.md](S:/agent-eval-platform/docs/resume/project-description.md)  

## 18. Reliability & High-Concurrency Acceptance (Phase 14)

Use safe/fake profiles for reliability verification to avoid consuming real LLM API keys.

Recommended scripts:

- `scripts/run-idempotency-concurrency-check.ps1`  
  Validates same `requestId` under concurrent submits only creates one task row.
- `scripts/run-outbox-check.ps1`  
  Validates `agent_task` and `outbox_message` consistency on create.
- `scripts/run-dispatcher-check.ps1`  
  Validates `outbox_message: PENDING -> SENT` and `agent_task: WAITING_DISPATCH -> QUEUED`.
- `scripts/run-worker-claim-check.ps1`  
  Validates worker claim chain and `WORKER_CLAIMED` evidence.
- `scripts/run-lease-recovery-check.ps1`  
  Validates expired lease recovery (`RUNNING -> QUEUED/TIMEOUT`).
- `scripts/run-rate-limit-check.ps1`  
  Validates Redis rate-limit behavior (`HTTP 429`).
- JMeter:
  - `docs/jmeter/agent-eval-platform-smoke.jmx`
  - `docs/jmeter/agent-eval-platform-rate-limit.jmx`

Reference:
- [Reliability Test Guide](S:/agent-eval-platform/docs/reliability-tests.md)

## 19. Security And Environment Notes

- Do not commit `.env`; keep it local only.
- `.env.example` is only a template for required variables.
- `123456` in scripts/docs is only for local demo test account examples.
- In real environments you must change `MYSQL_PASSWORD` and `JWT_SECRET`.
- `S:/coding_agent` is a Windows local example path and can be overridden by env vars.

## 20. Agent Task Scheduler Core

This milestone upgrades the platform from a basic task submission system to an Agent task platform with reliable scheduling, Worker crash recovery, and multi-Agent integration.

### State Machine

Core states: `CREATED`, `DISPATCHING`, `QUEUED`, `RUNNING`, `SUCCEEDED`, `FAILED`, `RETRYING`, `TIMEOUT`, `CANCELING`, `CANCELED`, `DEAD`.

Compatibility states are intentionally retained: `WAITING_DISPATCH`, `SUCCESS`, `CANCELLED`, `AGENT_FIXING`, and `RETESTING`. New code prefers `SUCCEEDED`, `CANCELED`, `RETRYING`, and `DEAD`, while reports and metrics remain compatible with old values.

All core transitions are validated by `TaskStatusMachine`. Status changes write `task_event_log`; execution logs continue to use `task_log` and remain SSE-compatible.

### Worker Lease / Heartbeat / Recovery

Worker claim uses conditional update with `id + status=QUEUED + attempt_count < maxAttempts`, then writes `worker_id`, `lease_until`, `heartbeat_at`, `started_at`, and increments `attempt_count`.

Heartbeat renews only tasks owned by the current Worker with `status=RUNNING + worker_id + lease_until > now`. Completion, failure, timeout, and recovery also use conditional updates to avoid races.

Expired `RUNNING` tasks are recovered as `RUNNING -> RETRYING -> QUEUED` when attempts remain, or `RUNNING -> DEAD` after max attempts.

### AgentRunner

Worker execution now goes through `AgentRunnerFactory`. `MockAgentRunner` supports tests, `LocalProcessAgentRunner` adapts the existing `AgentExecutor`, and `HttpAgentRunner` is a safe skeleton for a future remote Agent protocol.

Before running this version against an existing database, manually apply `docs/sql/phase14_agent_scheduler_core.sql`; the project does not auto-run this migration.

Detailed design: `docs/scheduler_design.md`. Migration SQL: `docs/sql/phase14_agent_scheduler_core.sql`. Resume material: `docs/resume_bullets.md`.
