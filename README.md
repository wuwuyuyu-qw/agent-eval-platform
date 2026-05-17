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
## Phase 8 新增内容（Python Coding Agent 对接）

### 1) 只读检查 `S:/coding_agent` 结论

- 发现脚本入口：`main.py`、`eval_runner.py`
- README 推荐运行方式是脚本方式（例如 `python main.py`）
- 未发现明确的打包 CLI 入口（未看到 `pyproject.toml` / `setup.py` / `setup.cfg`）
- 因此 Java 侧采用 `agent.execution.command-template` 可配置命令模板，不在代码中硬编码单一命令

### 2) Agent 执行配置

```yaml
agent:
  execution:
    enabled: false
    mode: local-process
    python-path: python
    agent-home: S:/coding_agent
    working-dir: S:/coding_agent
    command-template: "{python} -m coding_agent --repo {repoUrl} --branch {branchName} --task-type {taskType}"
    timeout-seconds: 300
    max-log-line-length: 2000
    log-stdout: true
    log-stderr: true
```

说明：
- `enabled` 默认 `false`，默认不执行本地 Python Agent
- `command-template` 支持占位符：`{python}`、`{agentHome}`、`{repoUrl}`、`{branchName}`、`{taskType}`、`{taskId}`、`{requestId}`、`{workerId}`
- 采用 `ProcessBuilder` 参数列表执行，不通过 `cmd.exe` / shell 拼接执行

### 3) Worker 与 Agent 执行链路

- Worker 抢占成功后：`QUEUED -> RUNNING`
- 若 `agent.execution.enabled=false`：保持 Phase 6 行为（任务停留 RUNNING，等待后续处理）
- 若 `agent.execution.enabled=true`：
  - 调用 `AgentExecutor`（当前实现 `LocalProcessAgentExecutor`）
  - 持续读取 stdout/stderr
  - stdout 记 `AGENT_STDOUT`，stderr 记 `AGENT_STDERR`
  - 退出码 `0`：`RUNNING -> SUCCESS`
  - 退出码非 `0`：`RUNNING -> FAILED`
  - 超时：强制结束进程，`RUNNING -> TIMEOUT`

### 4) 新增日志事件

- `AGENT_DISABLED`
- `AGENT_STARTED`
- `AGENT_STDOUT`
- `AGENT_STDERR`
- `AGENT_FINISHED`
- `AGENT_FAILED`
- `AGENT_TIMEOUT`
- `TASK_SUCCESS`
- `TASK_FAILED`

日志通过 `task_log` 持久化，Phase 7 的 SSE 订阅会实时推送这些 `task-log` 事件。

### 5) Fake 脚本（用于本地链路验证）

新增：
- `docs/scripts/fake_agent_success.py`
- `docs/scripts/fake_agent_fail.py`
- `docs/scripts/fake_agent_timeout.py`

示例启动参数（success）：

```powershell
mvn spring-boot:run "-Dspring-boot.run.arguments=--outbox.dispatcher.enabled=true --worker.enabled=true --worker.worker-id=local-worker-1 --agent.execution.enabled=true --agent.execution.command-template={python} S:/agent-eval-platform/docs/scripts/fake_agent_success.py"
```

示例启动参数（fail）：

```powershell
mvn spring-boot:run "-Dspring-boot.run.arguments=--outbox.dispatcher.enabled=true --worker.enabled=true --worker.worker-id=local-worker-1 --agent.execution.enabled=true --agent.execution.command-template={python} S:/agent-eval-platform/docs/scripts/fake_agent_fail.py"
```

示例启动参数（timeout）：

```powershell
mvn spring-boot:run "-Dspring-boot.run.arguments=--outbox.dispatcher.enabled=true --worker.enabled=true --worker.worker-id=local-worker-1 --agent.execution.enabled=true --agent.execution.timeout-seconds=2 --agent.execution.command-template={python} S:/agent-eval-platform/docs/scripts/fake_agent_timeout.py"
```

### 6) 安全边界（本阶段）

- 当前是本地进程执行，不具备 Docker 沙盒隔离
- 不建议对不可信仓库直接执行本地命令
- Phase 9 将引入 Docker 沙盒隔离与资源限制
- 本阶段默认关闭真实执行（`agent.execution.enabled=false`）

### 7) RabbitMQ ACK 策略（当前）

- 当前 Listener 保持自动 ACK
- 幂等与并发安全由数据库状态机 + 条件更新保证
- 若执行过程中 JVM 崩溃，任务可能停在 RUNNING，依赖 Phase 6 租约恢复机制回收
- 后续可增强为手动 ACK + 死信队列

## Phase 8 小修复：Dispatcher 与 Worker 同时启动竞态

在 `--outbox.dispatcher.enabled=true --worker.enabled=true` 同时启动时，可能出现 Worker 先消费消息、但任务仍处于 `WAITING_DISPATCH` 的短暂窗口。

本次修复：
- 新增 Worker 抢占重试配置：
  - `worker.claim-retry-count`（默认 `5`）
  - `worker.claim-retry-interval-ms`（默认 `300`）
- Listener 改为调用 `claimTaskWithRetry(taskId)`。
- 重试仅针对 `WAITING_DISPATCH / QUEUED`，用于吸收短暂时序竞态。
- 如果状态变为 `RUNNING / SUCCESS / FAILED / TIMEOUT / CANCELLED` 或任务不存在，则立即停止重试。
- `task_log` 仍只保留最终结果：`WORKER_CLAIMED` 或最终一次 `WORKER_CLAIM_SKIPPED`，避免重试刷屏。
- 最终一致性与互斥仍依赖数据库条件更新（`where id=? and status=QUEUED`），确保只有一个 Worker 能成功抢占到 `RUNNING`。

## Phase 9 新增内容（Docker 沙盒执行）

### 1) Phase 9 做了什么

- 保留 `local-process` 执行模式（Phase 8 不受影响）。
- 新增 `docker` 执行模式：`DockerAgentExecutor`。
- Worker 抢占成功后，`agent.execution.mode=docker` 时通过 `docker run` 执行 Agent 命令。
- 容器 stdout/stderr 继续写入 `task_log`（`AGENT_STDOUT` / `AGENT_STDERR`），并可通过 SSE 实时推送。
- 按容器退出结果更新任务终态：
  - `exitCode=0` -> `SUCCESS`
  - `exitCode!=0` -> `FAILED`
  - 超时 -> `TIMEOUT`
- 支持基础资源限制：`memory` / `cpus` / `pids-limit`。
- 支持任务级 workspace（`host-workspace-root/task-{taskId}`）。
- 执行结束可清理任务 workspace（`cleanup-workspace=true`）。

### 2) 执行器装配方式

- `LocalProcessAgentExecutor`：
  - `@ConditionalOnProperty(prefix="agent.execution", name="mode", havingValue="local-process", matchIfMissing=true)`
- `DockerAgentExecutor`：
  - `@ConditionalOnProperty(prefix="agent.execution", name="mode", havingValue="docker")`

这样可以避免 `AgentExecutor` 多 Bean 冲突。

### 3) 新增配置项

```yaml
agent:
  execution:
    enabled: false
    mode: local-process
  docker:
    docker-path: docker
    image: python:3.11-slim
    host-workspace-root: S:/agent-eval-platform/runtime/tasks
    container-workspace: /workspace
    container-task-dir: /task
    container-agent-home: /agent
    mount-agent-home: true
    network: none
    memory: 512m
    cpus: 1.0
    pids-limit: 256
    remove-container: true
    cleanup-workspace: true
    container-name-prefix: agent-eval-task-
    command-template: "{python} /workspace/docs/scripts/fake_agent_success.py"
```

说明：
- `agent.execution.enabled` 默认仍为 `false`。
- Docker 只有 `enabled=true` 且 `mode=docker` 才会实际执行。
- `agent.execution.command-template` 仍给 local-process 使用。
- `agent.docker.command-template` 给 docker 模式使用。

### 4) docker run 参数构造（参数列表，不走 shell）

核心参数形态：

```text
docker run [--rm]
  --name <prefix-taskId-rand>
  --network <network>
  --memory <memory>
  --cpus <cpus>
  --pids-limit <pids-limit>
  -v <host-project>:/workspace:ro
  -v <host-task-workspace>:/task
  -v <agent-home>:/agent:ro  (mount-agent-home=true 时)
  -w /task
  -e TASK_ID=...
  -e REQUEST_ID=...
  -e REPO_URL=...
  -e BRANCH_NAME=...
  -e TASK_TYPE=...
  -e WORKER_ID=...
  <image>
  <rendered command-template args>
```

### 5) workspace 创建与清理

- 执行前创建：`<host-workspace-root>/task-{taskId}`。
- 写入 `task.json` 元数据（taskId/requestId/repoUrl/branchName/taskType/workerId 等）。
- 执行后根据 `cleanup-workspace` 决定是否递归清理。

### 6) Docker 可用性检查与异常处理

- 仅在 `enabled=true` 且 `mode=docker` 且实际执行任务时检查 Docker（`docker version`）。
- 不在应用启动时强制检查，避免未安装 Docker 时启动失败。
- Docker 不可用/daemon 未启动/命令失败时：
  - 写 `AGENT_FAILED`
  - 返回 failed result
  - Worker 按现有逻辑将任务置 `FAILED`

### 7) Windows 使用注意事项

- 需要 Docker Desktop 已启动。
- 需要 `docker` 命令在 PowerShell 可用。
- 首次可能需要提前拉取镜像：`python:3.11-slim`。
- 若挂载路径有问题，请检查 Docker Desktop 文件共享配置（或改用可用绝对路径）。

### 8) 安全边界

- Docker 比 local-process 隔离更强，但不是绝对安全沙盒。
- 默认 `network=none`，降低网络风险。
- Java 项目目录与 `S:/coding_agent` 目录按只读挂载。
- 任务 workspace 单独读写挂载。
- 后续可增强：seccomp、cap-drop、只读 rootfs、非 root 用户、磁盘配额等。

### 9) Phase 9 测试命令

前置：

```powershell
docker version
docker run --rm python:3.11-slim python --version
```

测试 A（Docker fake success）：

```powershell
$env:AGENT_DOCKER_COMMAND_TEMPLATE = "{python} /workspace/docs/scripts/fake_agent_success.py"
mvn spring-boot:run "-Dspring-boot.run.arguments=--outbox.dispatcher.enabled=true --worker.enabled=true --worker.worker-id=local-worker-1 --agent.execution.enabled=true --agent.execution.mode=docker --agent.docker.network=none"
```

测试 B（Docker fake fail）：

```powershell
$env:AGENT_DOCKER_COMMAND_TEMPLATE = "{python} /workspace/docs/scripts/fake_agent_fail.py"
mvn spring-boot:run "-Dspring-boot.run.arguments=--outbox.dispatcher.enabled=true --worker.enabled=true --worker.worker-id=local-worker-1 --agent.execution.enabled=true --agent.execution.mode=docker --agent.docker.network=none"
```

测试 C（Docker fake timeout）：

```powershell
$env:AGENT_DOCKER_COMMAND_TEMPLATE = "{python} /workspace/docs/scripts/fake_agent_timeout.py"
mvn spring-boot:run "-Dspring-boot.run.arguments=--outbox.dispatcher.enabled=true --worker.enabled=true --worker.worker-id=local-worker-1 --agent.execution.enabled=true --agent.execution.mode=docker --agent.execution.timeout-seconds=2 --agent.docker.network=none"
```

SSE 实时日志：

```powershell
curl.exe -N -H "Authorization: Bearer <token>" "http://127.0.0.1:8080/api/tasks/<taskId>/logs/stream"
```
