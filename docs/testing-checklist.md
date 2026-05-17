# 最终验收清单（Phase 13）

## 1) 编译检查

```powershell
mvn clean package -DskipTests
```

## 2) 环境检查

```powershell
.\scripts\check-env.ps1
```

## 3) 安全开发模式启动

```powershell
.\scripts\start-dev.ps1
```

## 4) API 冒烟

```powershell
.\scripts\run-smoke-api.ps1
```

## 5) 限流测试

```powershell
.\scripts\run-rate-limit-check.ps1
```

## 6) fake success

```powershell
.\scripts\start-fake-agent.ps1 success
```

## 7) fake fail

```powershell
.\scripts\start-fake-agent.ps1 fail
```

## 8) fake timeout

```powershell
.\scripts\start-fake-agent.ps1 timeout
```

## 9) real coding-agent

```powershell
.\scripts\start-real-agent.ps1
```

## 10) JMeter

查看与执行：

- [docs/jmeter/README.md](S:/agent-eval-platform/docs/jmeter/README.md)
- `docs/jmeter/agent-eval-platform-smoke.jmx`
- `docs/jmeter/agent-eval-platform-rate-limit.jmx`
