# JMeter 压测说明（Phase 12）

## 1. 目的

- `agent-eval-platform-smoke.jmx`：做低压链路冒烟验证。
- `agent-eval-platform-rate-limit.jmx`：验证限流触发（HTTP 429）。

## 2. 压测前启动建议

为避免压测时触发真实 Agent 执行，建议用以下参数启动后端：

```powershell
mvn spring-boot:run "-Dspring-boot.run.arguments=--agent.execution.enabled=false --outbox.dispatcher.enabled=false --worker.enabled=false"
```

## 3. 变量默认值

- `PROTOCOL`: `http`
- `HOST`: `127.0.0.1`
- `PORT`: `8080`
- `USERNAME`: `test2`
- `PASSWORD`: `123456`

可在 JMeter GUI 或 `-J` 参数覆盖。

## 4. Non-GUI 运行命令

### 4.1 Smoke

```powershell
jmeter -n -t S:\agent-eval-platform\docs\jmeter\agent-eval-platform-smoke.jmx -l S:\agent-eval-platform\docs\jmeter\results\smoke.jtl -e -o S:\agent-eval-platform\docs\jmeter\reports\smoke
```

### 4.2 Rate limit

```powershell
jmeter -n -t S:\agent-eval-platform\docs\jmeter\agent-eval-platform-rate-limit.jmx -l S:\agent-eval-platform\docs\jmeter\results\rate-limit.jtl -e -o S:\agent-eval-platform\docs\jmeter\reports\rate-limit
```

若 `jmeter` 未加入 PATH，可使用完整路径：

```powershell
S:\dev\apache-jmeter\bin\jmeter.bat -n -t S:\agent-eval-platform\docs\jmeter\agent-eval-platform-smoke.jmx -l S:\agent-eval-platform\docs\jmeter\results\smoke.jtl -e -o S:\agent-eval-platform\docs\jmeter\reports\smoke
```

## 5. 结果检查

- `smoke.jtl`：检查错误率是否接近 0。
- `rate-limit.jtl`：检查是否出现 `429`（可用聚合报告或 `findstr "429"` 过滤）。

示例：

```powershell
Select-String -Path S:\agent-eval-platform\docs\jmeter\results\rate-limit.jtl -Pattern ",429,"
```

## 6. 压测强度（默认保守）

- Smoke：`threads=5`，`ramp-up=5s`，`loop=2`
- Rate limit：`threads=20`，`ramp-up=5s`，`loop=5`

该配置用于本机开发验证，不建议直接用于生产容量结论。
