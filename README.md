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

## 当前阶段（Phase 6）

已完成能力：

- Phase 1: 基础骨架
- Phase 2: 注册 / 登录 / JWT / BCrypt / UserContext
- Phase 3: 任务创建、幂等、详情、分页、取消、基础状态机
- Phase 4: Outbox 本地消息表（任务与消息同事务落库）
- Phase 5: Dispatcher 投递 RabbitMQ（Outbox `PENDING -> SENT`，Task `WAITING_DISPATCH -> QUEUED`）
- Phase 6: Worker 抢占 + 租约机制
  - RabbitMQ Consumer 监听 `agent.task.dispatch.queue`
  - Worker 抢占 `QUEUED -> RUNNING`
  - 写入 `worker_id`、`lease_until`、`heartbeat_at`，并递增 `attempt_count`
  - 心跳续约
  - 过期 `RUNNING` 任务恢复为 `QUEUED` 或 `TIMEOUT`

## 现有接口（路径保持不变）

- `POST /api/auth/register`
- `POST /api/auth/login`
- `GET /api/users/me`
- `POST /api/tasks`
- `GET /api/tasks/{id}`
- `GET /api/tasks`
- `POST /api/tasks/{id}/cancel`

## RabbitMQ 配置

- Exchange: `agent.task.exchange`
- Queue: `agent.task.dispatch.queue`
- RoutingKey: `agent.task.created`

## Worker 抢占设计

为什么需要抢占：

- RabbitMQ 可能重复投递消息
- 多个 Worker 可能同时收到同一类任务
- 必须依赖数据库条件更新保证同一时刻只有一个 Worker 抢占成功

抢占逻辑（简化）：

1. 监听到 `TASK_CREATED` 消息，读取 `taskId`
2. 仅当任务状态为 `QUEUED` 时尝试抢占
3. 使用条件更新（`where id=? and status=QUEUED`）推进到 `RUNNING`
4. 写入：
   - `worker_id`
   - `lease_until = now + leaseSeconds`
   - `heartbeat_at = now`
   - `started_at = IFNULL(started_at, now)`
   - `attempt_count = attempt_count + 1`
   - `version = version + 1`
5. 更新成功（影响 1 行）才算抢占成功

## 租约与心跳设计

为什么需要租约：

- Worker 可能宕机
- 没有租约时任务可能永久卡在 `RUNNING`

机制：

- 任务被抢占后写入 `lease_until`
- 心跳定时刷新 `heartbeat_at` 与 `lease_until`
- 条件：仅更新当前 `worker_id` 持有、且仍 `RUNNING`、且租约未过期的任务

## 过期恢复逻辑

扫描 `status=RUNNING and lease_until < now`：

- 若 `attempt_count < max_attempt_count`：
  - `RUNNING -> QUEUED`
  - 清空 `worker_id` / `lease_until` / `heartbeat_at`
  - 写 `error_message = worker lease expired, requeued`
- 若 `attempt_count >= max_attempt_count`：
  - `RUNNING -> TIMEOUT`
  - `finished_at = now`
  - 写 `error_message = worker lease expired and max attempts reached`

## 数据库变更（Phase 6）

`agent_task` 新增字段：

- `worker_id` VARCHAR(128)
- `lease_until` DATETIME
- `heartbeat_at` DATETIME
- `attempt_count` INT NOT NULL DEFAULT 0

新增索引：

- `idx_worker_lease (worker_id, lease_until)`
- `idx_status_lease (status, lease_until)`

脚本说明：

- 新库：`docs/sql/init.sql` 已包含新字段与索引
- 旧库迁移：`docs/sql/phase6_alter_agent_task.sql`
- 注意：迁移脚本使用普通 `ALTER TABLE ADD COLUMN/ADD KEY`，若重复执行可能出现 duplicate column/index 错误，请先检查后执行

## Worker 配置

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

说明：

- `worker.enabled` 默认 `false`
- `worker.enabled=true` 才启用监听与心跳
- `recover-expired-enabled` 默认 `false`
- `worker-id` 未配置时会自动生成（hostname + pid + suffix）

## Ack 策略说明

当前阶段使用默认自动 ack（未引入手动 ack 和死信队列）。

- 通过数据库状态机与条件更新保证幂等与并发安全
- 监听器内部捕获异常并记录日志，避免消费者线程异常退出
- 后续可增强为手动 ack + 死信队列

## 本阶段不做

- Python Agent 调用
- Docker 执行
- SSE 日志
- 报告生成
- 复杂多机调度中心

## 测试建议（Phase 6）

前置：

1. RabbitMQ 启动
2. MySQL 启动
3. 执行 `docs/sql/phase6_alter_agent_task.sql`（旧库）或使用新 `init.sql`

测试 1：Worker 抢占

1. 先启动：`--outbox.dispatcher.enabled=true --worker.enabled=false`，创建任务让其进入 `QUEUED`
2. 再启动：`--outbox.dispatcher.enabled=false --worker.enabled=true --worker.worker-id=local-worker-1`
3. 等待消费后检查：
   - `agent_task.status = RUNNING`
   - `worker_id = local-worker-1`
   - `lease_until`、`heartbeat_at` 非空
   - `attempt_count >= 1`

测试 2：重复消息幂等

- 重复投递同一 `taskId` 消息
- 因任务已 `RUNNING`，不会再次成功抢占
- `attempt_count` 不应异常连续增长

测试 3：租约过期恢复

1. 手动把 `lease_until` 改成过去时间
2. 启动参数增加 `--worker.recover-expired-enabled=true`
3. 等待恢复调度后检查：
   - `attempt_count < max`：`RUNNING -> QUEUED`，并清空 worker/lease/heartbeat
   - `attempt_count >= max`：`RUNNING -> TIMEOUT`，`finished_at` 非空

测试 4：Phase 5 回归

- Dispatcher 仍能推动 `WAITING_DISPATCH -> QUEUED`
- Outbox 仍能 `PENDING -> SENT`

测试 5：Phase 3 回归

- 任务详情、分页仍可用
- 未登录访问 `/api/tasks` 仍为 401

## 与 Phase 7 的关系

- Phase 7 将实现任务日志 + SSE 实时推送，展示 Worker 执行过程
- Phase 8 才对接 Python Coding Agent

## 快速开始

1. 准备 MySQL/Redis/RabbitMQ 本地环境（或修改配置）
2. 初始化数据库（新库 `init.sql`；旧库执行 Phase 6 迁移）
3. 编译项目：
   - `mvn clean package`
4. 启动项目：
   - `mvn spring-boot:run`

## 后续阶段规划

- Phase 7: 任务日志 + SSE 实时推送
- Phase 8: 对接 Python Coding Agent
- Phase 9: Docker 沙盒执行
- Phase 10: 评测报告 + 指标统计
- Phase 11: Redis 限流 + JMeter 压测 + README / 简历沉淀