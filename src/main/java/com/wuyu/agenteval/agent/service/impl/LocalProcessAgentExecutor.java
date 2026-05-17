package com.wuyu.agenteval.agent.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wuyu.agenteval.agent.config.AgentExecutionProperties;
import com.wuyu.agenteval.agent.dto.AgentExecutionRequest;
import com.wuyu.agenteval.agent.dto.AgentExecutionResult;
import com.wuyu.agenteval.agent.service.AgentExecutor;
import com.wuyu.agenteval.agent.support.AgentSemanticResultDetector;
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
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
    private static final Set<String> ESSENTIAL_ENV_KEYS = Set.of(
            "PATH",
            "PATHEXT",
            "SYSTEMROOT",
            "WINDIR",
            "COMSPEC",
            "TEMP",
            "TMP",
            "USERPROFILE",
            "HOME"
    );

    private final AgentExecutionProperties agentExecutionProperties;
    private final CommandTemplateRenderer commandTemplateRenderer;
    private final TaskLogService taskLogService;
    private final ObjectMapper objectMapper;

    @Override
    public AgentExecutionResult execute(AgentExecutionRequest request) {
        Instant start = Instant.now();
        Long taskId = request == null ? null : request.getTaskId();
        String workerId = request == null ? null : request.getWorkerId();
        Path taskWorkspace;

        try {
            taskWorkspace = prepareTaskWorkspace(request);
        } catch (Exception ex) {
            String error = "prepare local workspace failed: " + ex.getMessage();
            appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_FAILED.name(), error, workerId);
            return AgentExecutionResult.failed(-1, truncate(error), durationMs(start));
        }

        List<String> args;
        try {
            args = buildCommandArgs(request, taskWorkspace);
        } catch (Exception ex) {
            cleanupWorkspaceQuietly(taskWorkspace);
            String error = "render command failed: " + ex.getMessage();
            appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_FAILED.name(), error, workerId);
            return AgentExecutionResult.failed(-1, truncate(error), durationMs(start));
        }

        if (args.isEmpty()) {
            cleanupWorkspaceQuietly(taskWorkspace);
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
        AgentSemanticResultDetector semanticResultDetector =
                new AgentSemanticResultDetector(agentExecutionProperties.isSemanticResultEnabled());
        try {
            ProcessBuilder processBuilder = new ProcessBuilder(args);
            configureProcessEnvironment(processBuilder);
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
                    agentExecutionProperties.isLogStdout(),
                    semanticResultDetector
            ));
            stderrFuture = streamExecutor.submit(() -> consumeStream(
                    runningProcess.getErrorStream(),
                    taskId,
                    workerId,
                    TaskLogLevel.WARN.name(),
                    TaskLogEventType.AGENT_STDERR.name(),
                    agentExecutionProperties.isLogStderr(),
                    semanticResultDetector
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
                AgentSemanticResultDetector.SemanticResult semanticResult = semanticResultDetector.snapshot();
                if (semanticResult.semanticFailureDetected()) {
                    String semanticReason = normalizeValue(semanticResult.failureReason(), "semantic failure");
                    String semanticFailureMessage = "Agent semantic result failed: " + semanticReason;
                    appendTaskLogSafely(
                            taskId,
                            TaskLogLevel.ERROR.name(),
                            TaskLogEventType.AGENT_FAILED.name(),
                            semanticFailureMessage,
                            workerId
                    );
                    return AgentExecutionResult.failed(exitCode, truncate(semanticFailureMessage), durationMs(start));
                }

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
            cleanupWorkspaceQuietly(taskWorkspace);
        }
    }

    private List<String> buildCommandArgs(AgentExecutionRequest request, Path taskWorkspace) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("python", normalizeValue(agentExecutionProperties.getPythonPath(), "python"));
        placeholders.put("agentHome", normalizeValue(agentExecutionProperties.getAgentHome(), ""));
        placeholders.put("repoUrl", normalizeValue(request == null ? null : request.getRepoUrl(), ""));
        placeholders.put("branchName", normalizeValue(request == null ? null : request.getBranchName(), ""));
        placeholders.put("taskType", normalizeValue(request == null ? null : request.getTaskType(), ""));
        placeholders.put("taskId", request == null || request.getTaskId() == null ? "" : String.valueOf(request.getTaskId()));
        placeholders.put("requestId", normalizeValue(request == null ? null : request.getRequestId(), ""));
        placeholders.put("workerId", normalizeValue(request == null ? null : request.getWorkerId(), ""));
        placeholders.put("taskWorkspace", taskWorkspace == null ? "" : taskWorkspace.toAbsolutePath().normalize().toString());
        return commandTemplateRenderer.renderToArgs(agentExecutionProperties.getCommandTemplate(), placeholders);
    }

    private Path prepareTaskWorkspace(AgentExecutionRequest request) throws IOException {
        String rootPath = normalizeValue(agentExecutionProperties.getTaskWorkspaceRoot(), "S:/agent-eval-platform/runtime/tasks");
        Path root = Path.of(rootPath).toAbsolutePath().normalize();
        Files.createDirectories(root);

        Long taskId = request == null ? null : request.getTaskId();
        String dirName = taskId == null ? "task-unknown-" + UUID.randomUUID().toString().substring(0, 8) : "task-" + taskId;
        Path taskWorkspace = root.resolve(dirName).normalize();
        if (!taskWorkspace.startsWith(root)) {
            throw new IllegalStateException("task workspace is outside task-workspace-root");
        }
        Files.createDirectories(taskWorkspace);

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("taskId", request == null ? null : request.getTaskId());
        metadata.put("requestId", request == null ? null : request.getRequestId());
        metadata.put("repoUrl", request == null ? null : request.getRepoUrl());
        metadata.put("branchName", request == null ? null : request.getBranchName());
        metadata.put("taskType", request == null ? null : request.getTaskType());
        metadata.put("workerId", request == null ? null : request.getWorkerId());
        metadata.put("createdAt", LocalDateTime.now().toString());
        objectMapper.writeValue(taskWorkspace.resolve("task.json").toFile(), metadata);
        return taskWorkspace;
    }

    private void configureProcessEnvironment(ProcessBuilder processBuilder) {
        Map<String, String> env = processBuilder.environment();
        Map<String, String> systemEnv = System.getenv();
        env.clear();

        for (String key : ESSENTIAL_ENV_KEYS) {
            String value = findEnvValueIgnoreCase(systemEnv, key);
            if (value != null) {
                env.put(key, value);
            }
        }

        if (agentExecutionProperties.getEnvAllowList() == null || agentExecutionProperties.getEnvAllowList().isEmpty()) {
            return;
        }
        for (String key : agentExecutionProperties.getEnvAllowList()) {
            if (!StringUtils.hasText(key)) {
                continue;
            }
            String normalizedKey = key.trim();
            String value = findEnvValueIgnoreCase(systemEnv, normalizedKey);
            if (value != null) {
                env.put(normalizedKey, value);
            }
        }
    }

    private String findEnvValueIgnoreCase(Map<String, String> systemEnv, String key) {
        for (Map.Entry<String, String> entry : systemEnv.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private void consumeStream(
            InputStream stream,
            Long taskId,
            String workerId,
            String level,
            String eventType,
            boolean shouldLog,
            AgentSemanticResultDetector semanticResultDetector
    ) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, Charset.defaultCharset()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                semanticResultDetector.onLine(line);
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

    private void cleanupWorkspaceQuietly(Path taskWorkspace) {
        if (taskWorkspace == null || !agentExecutionProperties.isCleanupWorkspace()) {
            return;
        }
        try {
            deleteRecursively(taskWorkspace);
        } catch (Exception ex) {
            log.warn("Cleanup local task workspace failed: {}", taskWorkspace, ex);
        }
    }

    private void deleteRecursively(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                Files.deleteIfExists(dir);
                return FileVisitResult.CONTINUE;
            }
        });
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
