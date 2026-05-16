# agent-eval-platform

`agent-eval-platform` 是 Python Coding Agent 的平台化后端基础工程（Java 实现）。

## 项目定位

- Python 项目（能力层）: `S:\coding_agent` / [coding-agent-oss](https://github.com/wuwuyuyu-qw/coding-agent-oss)
- Java 项目（平台层）: 当前仓库 `agent-eval-platform`
- 关系说明:
  - Python Coding Agent 负责代码修复、测试执行、Agent 工作流
  - Java 平台负责用户、任务、调度、审计、状态编排等平台能力
  - Java 平台后续通过 HTTP 或命令行方式调用 Python Agent

> 本项目不会直接修改 Python Coding Agent 源码。

## 技术栈

- Java 17
- Spring Boot 3
- Maven
- MyBatis-Plus
- MySQL
- Redis
- RabbitMQ
- JWT
- Knife4j (OpenAPI)
- Lombok
- Spring Validation

## 当前阶段（Phase 7）

已完成能力：

- Phase 1: 项目骨架、统一返回、全局异常
- Phase 2: 注册/登录/JWT/BCrypt/UserContext
- Phase 3: 任务创建、幂等、详情、分页、取消、基础状态机
- Phase 4: Outbox 本地消息表（任务与消息同事务）
- Phase 5: Dispatcher 投递 RabbitMQ（`PENDING -> SENT`，`WAITING_DISPATCH -> QUEUED`）
- Phase 6: Worker 抢占 + 租约（`QUEUED -> RUNNING`、心跳、租约过期恢复）
- Phase 7: 任务日志 + SSE 实时推送

## 现有接口（保持不变）

- `POST /api/auth/register`
- `POST /api/auth/login`
- `GET /api/users/me`
- `POST /api/tasks`
- `GET /api/tasks/{id}`
- `GET /api/tasks`
- `POST /api/tasks/{id}/cancel`

## Phase 7 新增内容

### 1) task_log 持久化

新增表：`task_log`（见 `docs/sql/init.sql` / `docs/sql/phase7_create_task_log.sql`）

关键字段：

- `task_id`
- `user_id`
- `level`
- `event_type`
- `message`
- `worker_id`
- `created_at`

用途：

- 持久化任务生命周期关键日志
- 作为 SSE 事件历史补发数据源

### 2) 历史日志查询接口

- `GET /api/tasks/{taskId}/logs`
- 参数：`afterId`（可选）、`limit`（默认 100，最大 500）
- 返回：`Result<List<TaskLogVO>>`
- 按 `id` 升序

### 3) SSE 实时日志接口

- `GET /api/tasks/{taskId}/logs/stream`
- 参数：`lastEventId`（可选）
- 返回：`SseEmitter`（不包 `Result`）

推送事件：

- `connected`
- `task-log`

说明：

- 当前使用 Spring MVC `SseEmitter`
- 当前为单实例内存订阅管理（`taskId + userId` 维度）
- 多实例后续可通过 Redis Pub/Sub 或 MQ 广播扩展

### 4) 日志写入节点

当前在以下关键节点写日志：

- 任务创建成功：`TASK_CREATED`
- 任务入队成功：`TASK_QUEUED`
- 任务取消成功：`TASK_CANCELLED`
- Worker 抢占成功：`WORKER_CLAIMED`
- Worker 抢占跳过：`WORKER_CLAIM_SKIPPED`
- 租约过期重排队：`LEASE_EXPIRED_REQUEUED`
- 租约过期超时：`LEASE_EXPIRED_TIMEOUT`
- 任务抢占前尝试次数超限：`TASK_TIMEOUT`

注意：

- 心跳不会每次写 `task_log`，避免日志刷屏
- 日志写入失败不会中断主流程，仅记录应用日志

## 安全与隔离

- 日志查询/SSE 订阅都走 JWT 鉴权（`/api/**`）
- 只能查看/订阅当前用户自己的任务日志
- 非本人任务统一返回 `TASK_NOT_FOUND`

## RabbitMQ / Worker 关键配置

RabbitMQ：

- Exchange: `agent.task.exchange`
- Queue: `agent.task.dispatch.queue`
- RoutingKey: `agent.task.created`

Worker：

```yaml
worker:
  enabled: false
  worker-id: local-worker-1
  lease-seconds: 60
  heartbeat-interval-ms: 10000
  max-attempt-count: 3
  recover-expired-enabled: false
  recover-fixed-delay-ms: 15000
```

## SQL 迁移说明

- 新库初始化：`docs/sql/init.sql`
- Phase 6 旧库迁移：`docs/sql/phase6_alter_agent_task.sql`
- Phase 7 旧库迁移：`docs/sql/phase7_create_task_log.sql`

说明：

- 迁移脚本使用普通 `ALTER/CREATE` 语句
- 重复执行可能报 duplicate column/index/table，请先检查再执行

## SSE 使用提示

浏览器原生 `EventSource` 不方便带 `Authorization` header。
当前阶段推荐使用 `curl.exe -N` 或可自定义 header 的客户端调试；后续可扩展短期 SSE ticket/cookie 方案。

## 本阶段不做

- 前端页面
- Python Agent 调用
- Docker 执行
- 报告生成

## 测试建议（Phase 7）

### 前置

1. MySQL 启动
2. RabbitMQ 启动
3. 旧库执行 `docs/sql/phase7_create_task_log.sql`

### 测试 1：创建任务写日志

1. 启动：`--outbox.dispatcher.enabled=false --worker.enabled=false`
2. 登录并创建任务
3. SQL：`SELECT id, task_id, user_id, level, event_type, message FROM task_log WHERE task_id = ? ORDER BY id;`
4. 应看到 `TASK_CREATED`

### 测试 2：历史日志接口

1. 调 `GET /api/tasks/{taskId}/logs`
2. 应返回 `Result<List<TaskLogVO>>`
3. 不带 token 返回 401
4. 其他用户 token 查询返回 `TASK_NOT_FOUND`

### 测试 3：SSE 连接

```powershell
curl.exe -N -H "Authorization: Bearer <token>" "http://127.0.0.1:8080/api/tasks/{taskId}/logs/stream"
```

- 应先收到 `connected`
- 传 `lastEventId` 时应补发历史 `task-log`

### 测试 4：SSE 实时推送

1. 保持 SSE 连接打开
2. 启动 dispatcher 或 worker，触发 `TASK_QUEUED` / `WORKER_CLAIMED`
3. SSE 窗口应实时收到 `task-log`

### 测试 5：Phase 6 回归

- Dispatcher: `WAITING_DISPATCH -> QUEUED`
- Worker: `QUEUED -> RUNNING`
- 租约过期恢复：`RUNNING -> QUEUED` 或 `RUNNING -> TIMEOUT`

### 测试 6：取消任务日志

1. 创建新任务
2. 在 `WAITING_DISPATCH` 或 `QUEUED` 状态取消
3. 查询日志应看到 `TASK_CANCELLED`

## 与 Phase 8 的关系

- Phase 8 对接 Python Coding Agent 后，会把 Agent 执行过程日志写入 `task_log` 并通过 SSE 推送

## 快速开始

1. 准备 MySQL/Redis/RabbitMQ 本地环境（或修改配置）
2. 初始化数据库（新库用 `init.sql`；旧库执行迁移脚本）
3. 编译项目：`mvn clean package`
4. 启动项目：`mvn spring-boot:run`

## 后续阶段规划

- Phase 8: 对接 Python Coding Agent
- Phase 9: Docker 沙盒执行
- Phase 10: 评测报告 + 指标统计
- Phase 11: Redis 限流 + JMeter 压测 + README / 简历沉淀