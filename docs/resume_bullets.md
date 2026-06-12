# AgentEval：面向 Coding Agent 的异步任务调度与评测平台

## 技术栈

**Java、Spring Boot、MySQL、RabbitMQ、Redis、SSE、JWT、Outbox Pattern、Worker Lease、任务状态机、AgentRunner**

## 一句话概述

AgentEval 是一个面向 Coding Agent 的后端平台，用异步任务调度、可靠 Worker 执行和实时日志追踪，把代码修复/评测请求工程化为可恢复、可观测、可扩展的执行链路。

## 项目描述

1. 设计并实现 **异步任务调度平台**，覆盖任务创建、入队、Worker 执行、日志追踪、报告生成等核心链路。
2. 使用 **requestId 幂等 + Outbox Pattern + RabbitMQ** 保证任务提交与消息投递的一致性，降低重复提交和消息丢失风险。
3. 实现 **Worker 抢占 + lease + heartbeat + recovery**，通过数据库条件更新避免重复执行，并能在 Worker 崩溃后自动回收超时任务。
4. 抽象 **AgentRunner** 接口，支持 MOCK、LOCAL_PROCESS、HTTP 骨架和 Docker 兼容模式，降低平台与具体 Coding Agent 实现的耦合。
5. 打通 **SSE 实时日志 / TaskEventLog / 执行结果追踪**，支持任务状态变化审计、stdout/stderr 记录和失败原因定位。

## 60 秒面试介绍

我做的 AgentEval 是一个面向 Coding Agent 的异步任务调度与评测平台。用户提交任务后，平台先通过 requestId 做幂等，再把任务和 Outbox 消息放在同一个事务里，后续由 Dispatcher 投递到 RabbitMQ。Worker 消费消息后不会直接执行，而是先通过数据库条件更新抢占 `QUEUED` 任务，写入 workerId、lease、heartbeat 和 attempt，保证同一任务只会被一个 Worker 拿到。执行过程中 Worker 会续约，如果 Worker 崩溃，Recovery Scanner 会扫描 lease 过期的 RUNNING 任务，按最大重试次数重新入队或标记 DEAD。Agent 执行层通过 AgentRunner 抽象，不绑定某一种 Coding Agent 调用方式。日志侧保留 task_log 和 SSE，同时新增 TaskEventLog 记录状态流转，方便排查任务为什么失败、被重试或进入终态。

## 项目亮点

- 任务状态流转集中在状态机里，避免业务代码散落状态判断。
- Worker 执行所有权通过 CAS 条件更新控制，能应对并发抢占和恢复竞争。
- lease + heartbeat + recovery 解决 RUNNING 任务永久卡死问题。
- AgentRunner 降低平台与具体 Agent 实现耦合，便于后续接入多种 Coding Agent。
- task_log + SSE + TaskEventLog 同时覆盖实时可观测和事后审计。

## 项目不足

- 当前 HTTP AgentRunner 仍是安全骨架，尚未接入真实远程 Agent 协议。
- Recovery Scanner 仍是单表轮询，后续大规模任务需要分片扫描或调度锁。
- 缺少完整前端运维 Dashboard，本阶段主要覆盖后端可靠调度核心。
