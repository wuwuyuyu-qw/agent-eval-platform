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

## 当前阶段（Phase 3）

已完成能力：

- Phase 1 基础骨架（包结构、统一返回、全局异常、基础模块）
- Phase 2 认证主链路：
  - 用户注册接口：`POST /api/auth/register`
  - 用户登录接口：`POST /api/auth/login`
  - JWT 签发与解析能力（基于 `jwt.secret` 与 `jwt.expire-seconds`）
  - `/api/**` 统一 JWT 鉴权拦截（放行登录/注册）
  - 当前用户信息接口：`GET /api/users/me`
  - 密码使用 `BCrypt` 加密存储，登录使用 `matches` 校验
- Phase 3 任务基础能力：
  - 任务创建：`POST /api/tasks`
  - `requestId` 幂等控制
  - `user_id + request_id` 唯一索引兜底并发幂等
  - 任务详情：`GET /api/tasks/{id}`
  - 任务分页：`GET /api/tasks`
  - 基础任务状态机
  - 取消任务规则（仅 `WAITING_DISPATCH` / `QUEUED` 可取消）
  - 任务取消：`POST /api/tasks/{id}/cancel`
  - 当前阶段暂不接入 MQ / Worker / Docker / SSE / Python Agent

## Phase 3 接口说明

1. 创建任务
   - URL: `POST /api/tasks`
   - Body:
     ```json
     {
       "requestId": "req-001",
       "repoUrl": "https://github.com/example/demo",
       "branchName": "main",
       "taskType": "JAVA_MAVEN_TEST"
     }
     ```
   - 规则:
     - 必须登录
     - `requestId` 必填，长度 <= 64
     - `repoUrl` 必填，长度 <= 512
     - `branchName` 为空默认 `main`
     - `taskType` 为空默认 `JAVA_MAVEN_TEST`
     - `userId` 从 `UserContext` 获取，不接受前端传入
   - 返回: `Result<AgentTaskVO>`

2. 任务详情
   - URL: `GET /api/tasks/{id}`
   - 规则:
     - 必须登录
     - 仅允许查询当前用户自己的任务
   - 返回: `Result<AgentTaskVO>`

3. 任务分页查询
   - URL: `GET /api/tasks?pageNo=1&pageSize=10&status=WAITING_DISPATCH`
   - 参数:
     - `pageNo` 默认 1
     - `pageSize` 默认 10，最大 100
     - `status` 可选
   - 规则:
     - 必须登录
     - 仅查询当前用户任务
     - 按 `createdAt` 倒序
   - 返回: `Result<PageVO<AgentTaskVO>>`

4. 取消任务
   - URL: `POST /api/tasks/{id}/cancel`
   - 规则:
     - 必须登录
     - 仅允许取消当前用户自己的任务
     - 仅 `WAITING_DISPATCH` / `QUEUED` 允许取消
     - 成功后状态变为 `CANCELLED`
   - 返回: `Result<AgentTaskVO>`

## requestId 幂等设计

- 数据库唯一索引：`uk_user_request (user_id, request_id)`
- 业务流程：
  - 创建前先按 `(user_id, request_id)` 查询
  - 若存在，直接返回已有任务
  - 若并发插入触发 `DuplicateKeyException`，重新查询并返回已有任务
- 该方案不依赖内存判断，由数据库唯一约束兜底并发场景

## 基础任务状态机

本阶段允许（和预留）的状态流转：

- 本阶段已实现取消流转：
  - `WAITING_DISPATCH -> CANCELLED`
  - `QUEUED -> CANCELLED`
- 后续阶段预留：
  - `WAITING_DISPATCH -> QUEUED`
  - `QUEUED -> RUNNING`
  - `RUNNING -> AGENT_FIXING`
  - `AGENT_FIXING -> RETESTING`
  - `RETESTING -> SUCCESS`
  - `RUNNING -> SUCCESS`
  - `RUNNING -> FAILED`
  - `RUNNING -> TIMEOUT`

## 数据表

本阶段包含两张表：

- `user`
- `agent_task`

`agent_task` 索引设计：

- 唯一索引: (`user_id`, `request_id`) 用于幂等
- 普通索引: (`status`, `created_at`)
- 普通索引: (`user_id`, `status`)
- `version` 字段用于后续乐观锁

## 快速开始

1. 准备 MySQL/Redis/RabbitMQ 本地环境（或修改配置）。
2. 执行 `docs/sql/init.sql` 初始化数据库。
3. 编译项目：
   - `mvn clean package`
4. 启动项目：
   - `mvn spring-boot:run`

## 后续阶段规划

- Phase 4: Outbox 本地消息表，解决 DB 与 MQ 最终一致性
- Phase 5: RabbitMQ 异步任务分发
- Phase 6: Worker 抢占 + 租约机制
- Phase 7: 任务日志 + SSE 实时推送
- Phase 8: 对接 Python Coding Agent
- Phase 9: Docker 沙盒执行
- Phase 10: 评测报告 + 指标统计
- Phase 11: Redis 限流 + JMeter 压测 + README / 简历沉淀

## 说明

当前阶段刻意不实现以下能力：

- Outbox 模式
- RabbitMQ 消费处理
- Worker 执行器
- SSE 推送
- Docker 沙盒
- Python Agent 实际调用

以上将在后续阶段逐步落地。