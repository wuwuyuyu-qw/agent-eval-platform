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

## 当前阶段（Phase 4）

已完成能力：

- Phase 1 基础骨架（包结构、统一返回、全局异常、基础模块）
- Phase 2 认证主链路：注册 / 登录 / JWT / BCrypt / UserContext
- Phase 3 任务基础能力：
  - 任务创建：`POST /api/tasks`
  - `requestId` 幂等控制
  - `user_id + request_id` 唯一索引兜底并发幂等
  - 任务详情：`GET /api/tasks/{id}`
  - 任务分页：`GET /api/tasks`
  - 任务取消：`POST /api/tasks/{id}/cancel`
  - 基础状态机与取消规则（仅 `WAITING_DISPATCH` / `QUEUED` 可取消）
- Phase 4 Outbox 本地消息表：
  - 解决“任务写库成功但后续消息发送失败导致无人执行”的一致性问题
  - 在创建任务同一事务中写入 `agent_task` 和 `outbox_message`
  - 新增基础 Dispatcher（扫描 `PENDING`，本阶段仅日志模拟，不接 RabbitMQ）

## Phase 4 设计说明

### 1) 要解决的问题

仅依赖“先写 `agent_task`，再异步发 MQ”会存在一致性风险：

- `agent_task` 创建成功
- 但 MQ 发送失败
- 结果任务长期停留在等待状态，后续无人执行

### 2) 本阶段方案

- 引入 `outbox_message` 本地消息表
- 在 `createTask` 的同一数据库事务中同时写入：
  - `agent_task`
  - `outbox_message`（`TASK_CREATED` 事件，`PENDING` 状态）
- 后续由 Dispatcher 扫描 `PENDING` 消息并投递 MQ（Phase 5 接入 RabbitMQ）

### 3) 本阶段不做

- RabbitMQ 实际投递
- Worker 消费
- Docker 执行
- SSE 日志推送
- Python Agent 调用

## 现有接口（路径保持不变）

- `POST /api/auth/register`
- `POST /api/auth/login`
- `GET /api/users/me`
- `POST /api/tasks`
- `GET /api/tasks/{id}`
- `GET /api/tasks`
- `POST /api/tasks/{id}/cancel`

## Outbox 表结构

新增表：`outbox_message`

关键字段：

- `message_id`：业务唯一消息 ID（UUID）
- `aggregate_type`：聚合类型（当前固定 `AGENT_TASK`）
- `aggregate_id`：聚合主键（当前为 `taskId`）
- `event_type`：事件类型（当前 `TASK_CREATED`）
- `payload`：JSON 事件载荷
- `status`：消息状态（`PENDING` / `SENT` / `FAILED`）
- `retry_count`：重试次数
- `max_retry`：最大重试次数
- `next_retry_at`：下次可投递时间

## Outbox Dispatcher（当前行为）

- 提供手动方法：`dispatchPendingMessagesOnce()`
- 扫描条件：`status=PENDING` 且 `next_retry_at <= now`
- 排序与批次：按 `created_at` 升序，每次最多 20 条
- 本阶段默认行为：仅打印“would dispatch”日志，不自动改状态

## 与 Phase 5 的关系

- Phase 5 会把 Dispatcher 的“模拟发送”替换为真实 RabbitMQ 投递
- 并根据投递结果更新 outbox 状态（`SENT` / `FAILED` 与重试策略）

## 数据表

当前核心表：

- `user`
- `agent_task`
- `outbox_message`

## 快速开始

1. 准备 MySQL/Redis/RabbitMQ 本地环境（或修改配置）
2. 执行 `docs/sql/init.sql` 初始化数据库
3. 编译项目：
   - `mvn clean package`
4. 启动项目：
   - `mvn spring-boot:run`

## 后续阶段规划

- Phase 5: RabbitMQ 异步任务分发
- Phase 6: Worker 抢占 + 租约机制
- Phase 7: 任务日志 + SSE 实时推送
- Phase 8: 对接 Python Coding Agent
- Phase 9: Docker 沙盒执行
- Phase 10: 评测报告 + 指标统计
- Phase 11: Redis 限流 + JMeter 压测 + README / 简历沉淀