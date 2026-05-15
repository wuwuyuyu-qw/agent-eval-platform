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

## 当前阶段（Phase 2）

已完成能力：

- Phase 1 基础骨架（包结构、统一返回、全局异常、基础模块）
- 用户注册接口：`POST /api/auth/register`
- 用户登录接口：`POST /api/auth/login`
- JWT 签发与解析能力（基于 `jwt.secret` 与 `jwt.expire-seconds`）
- `/api/**` 统一 JWT 鉴权拦截（放行登录/注册）
- 当前用户信息接口：`GET /api/users/me`
- 用户列表查询从骨架升级为数据库真实查询
- 密码哈希工具（`BCrypt`，注册时加密存储，登录时使用 `matches` 校验）

### Phase 2 接口说明

1. 注册
   - URL: `POST /api/auth/register`
   - Body:
     ```json
     {
       "username": "alice",
       "password": "123456"
     }
     ```
   - 返回: `Result<LoginVO>`（含 `accessToken`、`tokenType`、`expireSeconds`、`user`）

2. 登录
   - URL: `POST /api/auth/login`
   - Body:
     ```json
     {
       "username": "alice",
       "password": "123456"
     }
     ```
   - 返回: `Result<LoginVO>`

3. 访问受保护接口
   - Header: `Authorization: Bearer <accessToken>`
   - 示例接口: `GET /api/users/me`、`GET /api/users`、`GET /api/tasks`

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
3. 编译项目:
   - `mvn clean package`
4. 启动项目:
   - `mvn spring-boot:run`

## 后续阶段规划

- Phase 3: 任务创建、幂等控制、状态机基础实现
- Phase 4: 对接 Python Coding Agent（HTTP/CLI）
- Phase 5: MQ 异步任务分发与回调处理
- Phase 6: 报告聚合、审计日志、可观测性完善
- Phase 7: 沙盒执行、资源隔离、安全加固

## 说明

本阶段刻意不实现以下能力：

- 登录增强能力（如 refresh token、多端会话管理、找回密码）
- RabbitMQ 消费实现
- Docker 沙盒
- SSE 推送
- Outbox 模式

以上将在后续阶段逐步落地。
