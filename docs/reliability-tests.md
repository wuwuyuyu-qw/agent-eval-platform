# Reliability & High-Concurrency Validation (Phase 14)

This document provides practical acceptance checks for idempotency, consistency, dispatch reliability, worker claim safety, lease recovery, and rate-limit behavior before GitHub delivery.

## 1. Why These Checks Matter

- High concurrency can break API-level assumptions if DB idempotency is weak.
- DB/MQ eventual consistency can break if task and message are not committed atomically.
- MQ duplicate delivery requires worker-side claim idempotency.
- Worker crash or hang can leave tasks stuck in `RUNNING` without lease recovery.
- Interface protection needs measurable rate-limit behavior (`HTTP 429`).

## 2. Startup Profiles for Reliability Checks

### 2.1 Safe baseline (no dispatcher, no worker, no real agent)

```powershell
mvn spring-boot:run "-Dspring-boot.run.arguments=--agent.execution.enabled=false --outbox.dispatcher.enabled=false --worker.enabled=false"
```

### 2.2 Dispatcher validation profile

```powershell
mvn spring-boot:run "-Dspring-boot.run.arguments=--agent.execution.enabled=false --outbox.dispatcher.enabled=true --worker.enabled=false"
```

### 2.3 Worker claim profile (fake success)

```powershell
$env:AGENT_EXECUTION_COMMAND_TEMPLATE = "{python} S:/agent-eval-platform/docs/scripts/fake_agent_success.py"
mvn spring-boot:run "-Dspring-boot.run.arguments=--outbox.dispatcher.enabled=true --worker.enabled=true --worker.worker-id=local-worker-1 --agent.execution.enabled=true --agent.execution.mode=local-process"
```

### 2.4 Lease recovery profile

```powershell
mvn spring-boot:run "-Dspring-boot.run.arguments=--agent.execution.enabled=false --outbox.dispatcher.enabled=false --worker.enabled=true --worker.recover-expired-enabled=true"
```

## 3. Reliability Scripts

## 3.1 `scripts/run-idempotency-concurrency-check.ps1`

Validates concurrent submission with **same** `requestId`.

- Default concurrent requests: `20`
- Expected:
  - responses may include `200` (and can include `429` if rate-limit enabled)
  - all successful responses should point to the same `taskId`
  - DB count for same `request_id` should be `1`

Run:

```powershell
.\scripts\run-idempotency-concurrency-check.ps1
```

## 3.2 `scripts/run-outbox-check.ps1`

Validates task creation and outbox message persistence relationship.

- Creates one task.
- Checks:
  - `agent_task` row exists.
  - matching `outbox_message` (`AGENT_TASK`, `TASK_CREATED`) exists.
  - outbox status is `PENDING` or `SENT`.

Run:

```powershell
.\scripts\run-outbox-check.ps1
```

## 3.3 `scripts/run-dispatcher-check.ps1`

Validates dispatcher state progression.

- Expected backend args:
  - `--outbox.dispatcher.enabled=true`
  - `--worker.enabled=false`
  - `--agent.execution.enabled=false`
- Checks after wait window:
  - `outbox_message`: `PENDING -> SENT`
  - `agent_task`: `WAITING_DISPATCH -> QUEUED`

Run:

```powershell
.\scripts\run-dispatcher-check.ps1
```

## 3.4 `scripts/run-worker-claim-check.ps1`

Validates worker claim chain (with fake agent success recommended).

- Expected backend args:
  - `--outbox.dispatcher.enabled=true`
  - `--worker.enabled=true`
  - `--agent.execution.enabled=true`
- Checks:
  - final task status is `SUCCESS`
  - `worker_id` not empty
  - `attempt_count >= 1`
  - `task_log` includes `WORKER_CLAIMED`

Run:

```powershell
.\scripts\run-worker-claim-check.ps1
```

## 3.5 `scripts/run-lease-recovery-check.ps1`

Validates expired lease recovery behavior.

- Expected backend args:
  - `--worker.enabled=true`
  - `--worker.recover-expired-enabled=true`
- Script force-updates one task into expired `RUNNING` state, then checks recovery.
- Expected:
  - usually `RUNNING -> QUEUED` and worker lease fields cleared, or
  - `RUNNING -> TIMEOUT` when attempt threshold is reached.

Run:

```powershell
.\scripts\run-lease-recovery-check.ps1
```

## 4. Full-Automated vs Semi-Automated

- Fully automated (when `mysql` CLI is available and DB credentials are correct):
  - `run-idempotency-concurrency-check.ps1`
  - `run-outbox-check.ps1`
  - `run-dispatcher-check.ps1`
  - `run-worker-claim-check.ps1`
- Semi-automated:
  - `run-lease-recovery-check.ps1`
  - reason: depends on recovery scheduler profile and timing window.

## 5. Key Indexes to Mention in Interview

- `agent_task`: unique `uk_user_request(user_id, request_id)`
- `agent_task`: `idx_status_created_at(status, created_at)`
- `outbox_message`: `idx_status_next_retry(status, next_retry_at)`
- `agent_task`: `idx_status_lease(status, lease_until)`
- `task_log`: `idx_task_id_id(task_id, id)`
- `task_report`: unique `uk_task_report_task(task_id)`

## 6. How to Explain in Interviews

- Idempotency: API + DB unique index + duplicate key fallback.
- Consistency: outbox in same transaction with business row.
- Dispatch reliability: retryable pending outbox and sent marker.
- Claim safety: DB conditional update prevents duplicate execution.
- Crash recovery: lease timeout requeue/timeout keeps system unstuck.
- Protection: Redis fixed-window rate-limit with `429` responses.
- Performance evidence: JMeter smoke + rate-limit scenarios.
