package com.wuyu.agenteval.agent.service.impl;

import com.wuyu.agenteval.agent.config.AgentExecutionProperties;
import com.wuyu.agenteval.agent.dto.AgentExecutionRequest;
import com.wuyu.agenteval.agent.dto.AgentExecutionResult;
import com.wuyu.agenteval.agent.service.AgentExecutor;
import com.wuyu.agenteval.agent.support.CommandTemplateRenderer;
import com.wuyu.agenteval.log.enums.TaskLogEventType;
import com.wuyu.agenteval.log.enums.TaskLogLevel;
import com.wuyu.agenteval.log.service.TaskLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "agent.execution", name = "mode", havingValue = "local-process", matchIfMissing = true)
public class LocalProcessAgentExecutor implements AgentExecutor {

    private static final long STREAM_JOIN_TIMEOUT_SECONDS = 5L;
    private static final long DESTROY_GRACE_SECONDS = 3L;

    private final AgentExecutionProperties agentExecutionProperties;
    private final CommandTemplateRenderer commandTemplateRenderer;
    private final TaskLogService taskLogService;

    @Override
    public AgentExecutionResult execute(AgentExecutionRequest request) {
        Instant start = Instant.now();
        Long taskId = request == null ? null : request.getTaskId();
        String workerId = request == null ? null : request.getWorkerId();

        List<String> args;
        try {
            args = buildCommandArgs(request);
        } catch (Exception ex) {
            String error = "render command failed: " + ex.getMessage();
            appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_FAILED.name(), error, workerId);
            return AgentExecutionResult.failed(-1, truncate(error), durationMs(start));
        }

        if (args.isEmpty()) {
            String error = "agent command args is empty";
            appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_FAILED.name(), error, workerId);
            return AgentExecutionResult.failed(-1, truncate(error), durationMs(start));
        }

        appendTaskLogSafely(
                taskId,
                TaskLogLevel.INFO.name(),
                TaskLogEventType.AGENT_STARTED.name(),
                "Python agent execution started",
                workerId
        );

        ExecutorService streamExecutor = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable);
            thread.setName("agent-exec-stream");
            thread.setDaemon(true);
            return thread;
        });

        Process process = null;
        Future<?> stdoutFuture = null;
        Future<?> stderrFuture = null;
        try {
            ProcessBuilder processBuilder = new ProcessBuilder(args);
            String workingDir = resolveWorkingDir();
            if (StringUtils.hasText(workingDir)) {
                processBuilder.directory(new File(workingDir));
            }
            process = processBuilder.start();

            Process runningProcess = process;
            stdoutFuture = streamExecutor.submit(() -> consumeStream(
                    runningProcess.getInputStream(),
                    taskId,
                    workerId,
                    TaskLogLevel.INFO.name(),
                    TaskLogEventType.AGENT_STDOUT.name(),
                    agentExecutionProperties.isLogStdout()
            ));
            stderrFuture = streamExecutor.submit(() -> consumeStream(
                    runningProcess.getErrorStream(),
                    taskId,
                    workerId,
                    TaskLogLevel.WARN.name(),
                    TaskLogEventType.AGENT_STDERR.name(),
                    agentExecutionProperties.isLogStderr()
            ));

            long timeoutSeconds = Math.max(1L, agentExecutionProperties.getTimeoutSeconds());
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroy();
                if (!process.waitFor(DESTROY_GRACE_SECONDS, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
                joinStreamReaders(stdoutFuture, stderrFuture);
                String timeoutMessage = "Python agent execution timeout";
                appendTaskLogSafely(
                        taskId,
                        TaskLogLevel.ERROR.name(),
                        TaskLogEventType.AGENT_TIMEOUT.name(),
                        timeoutMessage,
                        workerId
                );
                return AgentExecutionResult.timeout(timeoutMessage, durationMs(start));
            }

            int exitCode = process.exitValue();
            joinStreamReaders(stdoutFuture, stderrFuture);
            if (exitCode == 0) {
                appendTaskLogSafely(
                        taskId,
                        TaskLogLevel.INFO.name(),
                        TaskLogEventType.AGENT_FINISHED.name(),
                        "Python agent execution finished",
                        workerId
                );
                return AgentExecutionResult.success(exitCode, durationMs(start));
            }

            String failureMessage = "Python agent exited with code " + exitCode;
            appendTaskLogSafely(
                    taskId,
                    TaskLogLevel.ERROR.name(),
                    TaskLogEventType.AGENT_FAILED.name(),
                    failureMessage,
                    workerId
            );
            return AgentExecutionResult.failed(exitCode, truncate(failureMessage), durationMs(start));
        } catch (Exception ex) {
            if (process != null) {
                process.destroyForcibly();
            }
            joinStreamReaders(stdoutFuture, stderrFuture);
            String error = "execute python agent failed: " + ex.getMessage();
            appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_FAILED.name(), error, workerId);
            log.error("Execute python agent failed, taskId={}", taskId, ex);
            return AgentExecutionResult.failed(-1, truncate(error), durationMs(start));
        } finally {
            streamExecutor.shutdownNow();
        }
    }

    private List<String> buildCommandArgs(AgentExecutionRequest request) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("python", normalizeValue(agentExecutionProperties.getPythonPath(), "python"));
        placeholders.put("agentHome", normalizeValue(agentExecutionProperties.getAgentHome(), ""));
        placeholders.put("repoUrl", normalizeValue(request == null ? null : request.getRepoUrl(), ""));
        placeholders.put("branchName", normalizeValue(request == null ? null : request.getBranchName(), ""));
        placeholders.put("taskType", normalizeValue(request == null ? null : request.getTaskType(), ""));
        placeholders.put("taskId", request == null || request.getTaskId() == null ? "" : String.valueOf(request.getTaskId()));
        placeholders.put("requestId", normalizeValue(request == null ? null : request.getRequestId(), ""));
        placeholders.put("workerId", normalizeValue(request == null ? null : request.getWorkerId(), ""));
        return commandTemplateRenderer.renderToArgs(agentExecutionProperties.getCommandTemplate(), placeholders);
    }

    private void consumeStream(
            InputStream stream,
            Long taskId,
            String workerId,
            String level,
            String eventType,
            boolean shouldLog
    ) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, Charset.defaultCharset()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!shouldLog) {
                    continue;
                }
                String normalized = truncate(line);
                if (!StringUtils.hasText(normalized)) {
                    continue;
                }
                appendTaskLogSafely(taskId, level, eventType, normalized, workerId);
            }
        } catch (Exception ex) {
            log.warn("Read python agent stream failed, taskId={}, eventType={}", taskId, eventType, ex);
        }
    }

    private void joinStreamReaders(Future<?> stdoutFuture, Future<?> stderrFuture) {
        waitFuture(stdoutFuture);
        waitFuture(stderrFuture);
    }

    private void waitFuture(Future<?> future) {
        if (future == null) {
            return;
        }
        try {
            future.get(STREAM_JOIN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ex) {
            log.debug("Wait stream reader interrupted", ex);
        }
    }

    private long durationMs(Instant start) {
        return Duration.between(start, Instant.now()).toMillis();
    }

    private String resolveWorkingDir() {
        if (StringUtils.hasText(agentExecutionProperties.getWorkingDir())) {
            return agentExecutionProperties.getWorkingDir().trim();
        }
        if (StringUtils.hasText(agentExecutionProperties.getAgentHome())) {
            return agentExecutionProperties.getAgentHome().trim();
        }
        return null;
    }

    private String truncate(String text) {
        String value = normalizeValue(text, "");
        int maxLength = Math.max(1, agentExecutionProperties.getMaxLogLineLength());
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private String normalizeValue(String value, String defaultValue) {
        if (!StringUtils.hasText(value)) {
            return defaultValue;
        }
        return value.trim();
    }

    private void appendTaskLogSafely(Long taskId, String level, String eventType, String message, String workerId) {
        if (taskId == null) {
            return;
        }
        try {
            taskLogService.appendLog(taskId, level, eventType, message, workerId);
        } catch (Exception ex) {
            log.warn("Append agent execution log failed, taskId={}, eventType={}", taskId, eventType, ex);
        }
    }
}
