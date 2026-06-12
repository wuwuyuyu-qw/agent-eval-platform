# Agent Task Scheduler Core Design

## Scope

This milestone upgrades the existing task system without replacing it. The platform keeps the current Outbox, RabbitMQ, task_log, SSE, report, Worker claim, heartbeat, and lease recovery flows, then adds a stricter state machine, TaskEventLog, per-task retry limits, and AgentRunner abstraction.

## State Machine

Core states: `CREATED`, `DISPATCHING`, `QUEUED`, `RUNNING`, `SUCCEEDED`, `FAILED`, `RETRYING`, `TIMEOUT`, `CANCELING`, `CANCELED`, `DEAD`.

Compatibility states kept in code:

- `WAITING_DISPATCH`: existing dispatch-waiting status, compatible with `DISPATCHING`.
- `SUCCESS`: existing success status, compatible with `SUCCEEDED`.
- `CANCELLED`: existing British spelling, compatible with `CANCELED`.
- `AGENT_FIXING` and `RETESTING`: legacy reserved states, retained for old data and tests.

All core transitions are validated by `TaskStatusMachine`. Illegal transitions throw `BusinessException` with `TASK_STATUS_ILLEGAL`. Status changes write `task_event_log` through `TaskEventLogService`.

## Worker Lease

Worker claim remains CAS-based:

- `WHERE id = ? AND status = 'QUEUED' AND attempt_count < maxAttempts`
- Claim writes `worker_id`, `lease_until`, `heartbeat_at`, `started_at`, and increments `attempt_count`.

Heartbeat remains ownership-based:

- `WHERE status = 'RUNNING' AND worker_id = ? AND lease_until > now`
- Heartbeat updates `heartbeat_at` and extends `lease_until`.

Completion and failure also require ownership:

- `WHERE id = ? AND status = 'RUNNING' AND worker_id = ?`

This prevents duplicate Workers from completing or failing a task after ownership changes.

## Recovery

The recovery scanner loads expired `RUNNING` tasks by `lease_until`.

- If `attempt_count < maxAttempts`, it transitions `RUNNING -> RETRYING -> QUEUED`.
- If `attempt_count >= maxAttempts`, it transitions `RUNNING -> DEAD`.

Both paths use conditional updates with `status = RUNNING` and `lease_until < now`, so a normal Worker completion racing with recovery wins or loses atomically.

## AgentRunner

The new runner abstraction is:

```java
public interface AgentRunner {
    AgentRunResult run(AgentRunRequest request);
    boolean supports(AgentType type);
}
```

Supported types:

- `LOCAL_PROCESS`
- `HTTP`
- `MOCK`
- `DOCKER` for compatibility with the existing Docker executor mode.

`LocalProcessAgentRunner` adapts the existing `AgentExecutor`, preserving current local-process and Docker behavior. `MockAgentRunner` is used for tests and local scheduler validation. `HttpAgentRunner` is a safe skeleton that returns an explicit unimplemented failure.

The Worker selects a runner through `AgentRunnerFactory`. Runner exceptions are converted to failed results, so Worker threads do not crash. stdout and stderr summaries are written to `task_log`; final errors are written to `error_message` and `last_error`.

## Database

`agent_task` keeps existing `attempt_count` as the actual attempt counter. Phase 14 adds:

- `max_attempts`
- `last_error`

`task_event_log` records task id, user id, event, from status, to status, worker id, and reason.

Migration file: `docs/sql/phase14_agent_scheduler_core.sql`. Apply it manually before running this version against an existing database; the project does not use Flyway or Liquibase for this migration.
