package com.wuyu.agenteval.agent.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wuyu.agenteval.agent.config.AgentDockerProperties;
import com.wuyu.agenteval.agent.config.AgentExecutionProperties;
import com.wuyu.agenteval.agent.dto.AgentExecutionRequest;
import com.wuyu.agenteval.agent.dto.AgentExecutionResult;
import com.wuyu.agenteval.agent.service.AgentExecutor;
import com.wuyu.agenteval.agent.support.AgentSemanticResultDetector;
import com.wuyu.agenteval.agent.support.CommandTemplateRenderer;
import com.wuyu.agenteval.agent.support.DockerAvailabilityChecker;
import com.wuyu.agenteval.log.enums.TaskLogEventType;
import com.wuyu.agenteval.log.enums.TaskLogLevel;
import com.wuyu.agenteval.log.service.TaskLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "agent.execution", name = "mode", havingValue = "docker")
public class DockerAgentExecutor implements AgentExecutor {

    private static final long STREAM_JOIN_TIMEOUT_SECONDS = 5L;
    private static final long DESTROY_GRACE_SECONDS = 3L;

    private final AgentExecutionProperties agentExecutionProperties;
    private final AgentDockerProperties agentDockerProperties;
    private final CommandTemplateRenderer commandTemplateRenderer;
    private final DockerAvailabilityChecker dockerAvailabilityChecker;
    private final TaskLogService taskLogService;
    private final ObjectMapper objectMapper;

    @Override
    public AgentExecutionResult execute(AgentExecutionRequest request) {
        Instant start = Instant.now();
        Long taskId = request == null ? null : request.getTaskId();
        String workerId = request == null ? null : request.getWorkerId();

        appendTaskLogSafely(
                taskId,
                TaskLogLevel.INFO.name(),
                TaskLogEventType.AGENT_STARTED.name(),
                "Docker agent execution started",
                workerId
        );

        DockerAvailabilityChecker.DockerCheckResult dockerCheck = dockerAvailabilityChecker
                .check(agentDockerProperties.getDockerPath());
        if (!dockerCheck.isAvailable()) {
            String error = "docker is unavailable: " + dockerCheck.getMessage();
            appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_FAILED.name(), error, workerId);
            return AgentExecutionResult.failed(-1, truncate(error), durationMs(start));
        }

        Path taskWorkspace;
        try {
            taskWorkspace = prepareTaskWorkspace(request);
        } catch (Exception ex) {
            String error = "prepare docker workspace failed: " + ex.getMessage();
            appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_FAILED.name(), error, workerId);
            return AgentExecutionResult.failed(-1, truncate(error), durationMs(start));
        }

        List<String> dockerCommand;
        try {
            dockerCommand = buildDockerCommand(request, taskWorkspace);
        } catch (Exception ex) {
            cleanupWorkspaceQuietly(taskWorkspace);
            String error = "build docker command failed: " + ex.getMessage();
            appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_FAILED.name(), error, workerId);
            return AgentExecutionResult.failed(-1, truncate(error), durationMs(start));
        }

        ExecutorService streamExecutor = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable);
            thread.setName("docker-agent-exec-stream");
            thread.setDaemon(true);
            return thread;
        });
        Process process = null;
        Future<?> stdoutFuture = null;
        Future<?> stderrFuture = null;
        AgentSemanticResultDetector semanticResultDetector =
                new AgentSemanticResultDetector(agentExecutionProperties.isSemanticResultEnabled());
        try {
            process = new ProcessBuilder(dockerCommand).start();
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
                String timeoutMessage = "Docker agent execution timeout";
                appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_TIMEOUT.name(), timeoutMessage, workerId);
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
                        "Docker agent execution finished",
                        workerId
                );
                return AgentExecutionResult.success(exitCode, durationMs(start));
            }

            String failedMessage = "Docker agent exited with code " + exitCode;
            appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_FAILED.name(), failedMessage, workerId);
            return AgentExecutionResult.failed(exitCode, truncate(failedMessage), durationMs(start));
        } catch (Exception ex) {
            if (process != null) {
                process.destroyForcibly();
            }
            joinStreamReaders(stdoutFuture, stderrFuture);
            String error = "execute docker agent failed: " + ex.getMessage();
            appendTaskLogSafely(taskId, TaskLogLevel.ERROR.name(), TaskLogEventType.AGENT_FAILED.name(), error, workerId);
            log.error("Execute docker agent failed, taskId={}", taskId, ex);
            return AgentExecutionResult.failed(-1, truncate(error), durationMs(start));
        } finally {
            streamExecutor.shutdownNow();
            cleanupWorkspaceQuietly(taskWorkspace);
        }
    }

    private Path prepareTaskWorkspace(AgentExecutionRequest request) throws IOException {
        Path root = Path.of(normalizeValue(agentDockerProperties.getHostWorkspaceRoot(), "runtime/tasks"))
                .toAbsolutePath()
                .normalize();
        Files.createDirectories(root);

        Long taskId = request == null ? null : request.getTaskId();
        String dirName = taskId == null
                ? "task-unknown-" + UUID.randomUUID().toString().substring(0, 8).toLowerCase(Locale.ROOT)
                : "task-" + taskId;
        Path taskWorkspace = root.resolve(dirName).normalize();
        if (!taskWorkspace.startsWith(root)) {
            throw new IllegalStateException("task workspace is outside host-workspace-root");
        }
        Files.createDirectories(taskWorkspace);

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("taskId", request == null ? null : request.getTaskId());
        metadata.put("userId", request == null ? null : request.getUserId());
        metadata.put("requestId", request == null ? null : request.getRequestId());
        metadata.put("repoUrl", request == null ? null : request.getRepoUrl());
        metadata.put("branchName", request == null ? null : request.getBranchName());
        metadata.put("taskType", request == null ? null : request.getTaskType());
        metadata.put("workerId", request == null ? null : request.getWorkerId());
        objectMapper.writeValue(taskWorkspace.resolve("task.json").toFile(), metadata);
        return taskWorkspace;
    }

    private List<String> buildDockerCommand(AgentExecutionRequest request, Path taskWorkspace) {
        String dockerPath = normalizeValue(agentDockerProperties.getDockerPath(), "docker");
        String image = normalizeValue(agentDockerProperties.getImage(), "python:3.11-slim");
        String containerWorkspace = normalizeValue(agentDockerProperties.getContainerWorkspace(), "/workspace");
        String containerTaskDir = normalizeValue(agentDockerProperties.getContainerTaskDir(), "/task");
        String containerAgentHome = normalizeValue(agentDockerProperties.getContainerAgentHome(), "/agent");

        List<String> command = new ArrayList<>();
        command.add(dockerPath);
        command.add("run");
        if (agentDockerProperties.isRemoveContainer()) {
            command.add("--rm");
        }
        command.add("--name");
        command.add(buildContainerName(request == null ? null : request.getTaskId()));
        if (StringUtils.hasText(agentDockerProperties.getNetwork())) {
            command.add("--network");
            command.add(agentDockerProperties.getNetwork().trim());
        }
        if (StringUtils.hasText(agentDockerProperties.getMemory())) {
            command.add("--memory");
            command.add(agentDockerProperties.getMemory().trim());
        }
        if (StringUtils.hasText(agentDockerProperties.getCpus())) {
            command.add("--cpus");
            command.add(agentDockerProperties.getCpus().trim());
        }
        if (agentDockerProperties.getPidsLimit() > 0) {
            command.add("--pids-limit");
            command.add(String.valueOf(agentDockerProperties.getPidsLimit()));
        }

        String hostProjectDir = Path.of("").toAbsolutePath().normalize().toString();
        command.add("-v");
        command.add(hostProjectDir + ":" + containerWorkspace + ":ro");
        command.add("-v");
        command.add(taskWorkspace.toAbsolutePath().normalize() + ":" + containerTaskDir);

        if (agentDockerProperties.isMountAgentHome() && StringUtils.hasText(agentExecutionProperties.getAgentHome())) {
            command.add("-v");
            command.add(agentExecutionProperties.getAgentHome().trim() + ":" + containerAgentHome + ":ro");
        }

        command.add("-w");
        command.add(containerTaskDir);

        appendEnv(command, "TASK_ID", request == null || request.getTaskId() == null ? "" : String.valueOf(request.getTaskId()));
        appendEnv(command, "REQUEST_ID", request == null ? "" : request.getRequestId());
        appendEnv(command, "REPO_URL", request == null ? "" : request.getRepoUrl());
        appendEnv(command, "BRANCH_NAME", request == null ? "" : request.getBranchName());
        appendEnv(command, "TASK_TYPE", request == null ? "" : request.getTaskType());
        appendEnv(command, "WORKER_ID", request == null ? "" : request.getWorkerId());

        command.add(image);
        command.addAll(buildContainerCommandArgs(request, containerWorkspace, containerTaskDir, containerAgentHome));
        return command;
    }

    private List<String> buildContainerCommandArgs(
            AgentExecutionRequest request,
            String containerWorkspace,
            String containerTaskDir,
            String containerAgentHome
    ) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("python", "python");
        placeholders.put("taskId", request == null || request.getTaskId() == null ? "" : String.valueOf(request.getTaskId()));
        placeholders.put("requestId", normalizeValue(request == null ? null : request.getRequestId(), ""));
        placeholders.put("repoUrl", normalizeValue(request == null ? null : request.getRepoUrl(), ""));
        placeholders.put("branchName", normalizeValue(request == null ? null : request.getBranchName(), ""));
        placeholders.put("taskType", normalizeValue(request == null ? null : request.getTaskType(), ""));
        placeholders.put("workerId", normalizeValue(request == null ? null : request.getWorkerId(), ""));
        placeholders.put("taskWorkspace", containerTaskDir);
        placeholders.put("containerWorkspace", containerWorkspace);
        placeholders.put("containerTaskDir", containerTaskDir);
        placeholders.put("containerAgentHome", containerAgentHome);
        return commandTemplateRenderer.renderToArgs(agentDockerProperties.getCommandTemplate(), placeholders);
    }

    private void appendEnv(List<String> command, String key, String value) {
        command.add("-e");
        command.add(key + "=" + normalizeValue(value, ""));
    }

    private String buildContainerName(Long taskId) {
        String prefix = normalizeValue(agentDockerProperties.getContainerNamePrefix(), "agent-eval-task-");
        String idPart = taskId == null ? "unknown" : String.valueOf(taskId);
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toLowerCase(Locale.ROOT);
        return prefix + idPart + "-" + suffix;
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
            log.warn("Read docker agent stream failed, taskId={}, eventType={}", taskId, eventType, ex);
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
            log.debug("Wait docker stream reader interrupted", ex);
        }
    }

    private void cleanupWorkspaceQuietly(Path taskWorkspace) {
        if (taskWorkspace == null || !agentDockerProperties.isCleanupWorkspace()) {
            return;
        }
        try {
            deleteRecursively(taskWorkspace);
        } catch (Exception ex) {
            log.warn("Cleanup task workspace failed: {}", taskWorkspace, ex);
        }
    }

    private void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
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

    private long durationMs(Instant start) {
        return Duration.between(start, Instant.now()).toMillis();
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
            log.warn("Append docker execution log failed, taskId={}, eventType={}", taskId, eventType, ex);
        }
    }
}
