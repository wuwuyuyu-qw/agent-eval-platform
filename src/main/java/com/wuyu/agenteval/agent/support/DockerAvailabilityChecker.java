package com.wuyu.agenteval.agent.support;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class DockerAvailabilityChecker {

    private static final long DEFAULT_TIMEOUT_SECONDS = 5L;

    public DockerCheckResult check(String dockerPath) {
        String path = StringUtils.hasText(dockerPath) ? dockerPath.trim() : "docker";
        List<String> command = new ArrayList<>();
        command.add(path);
        command.add("version");
        command.add("--format");
        command.add("{{.Server.Version}}");

        Process process = null;
        try {
            process = new ProcessBuilder(command).start();
            boolean finished = process.waitFor(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return DockerCheckResult.unavailable("docker version timeout");
            }
            if (process.exitValue() != 0) {
                return DockerCheckResult.unavailable("docker version exit code: " + process.exitValue());
            }
            return DockerCheckResult.available();
        } catch (Exception ex) {
            if (process != null) {
                process.destroyForcibly();
            }
            return DockerCheckResult.unavailable(ex.getMessage());
        }
    }

    @Getter
    @RequiredArgsConstructor
    public static class DockerCheckResult {

        private final boolean available;

        private final String message;

        public static DockerCheckResult available() {
            return new DockerCheckResult(true, "ok");
        }

        public static DockerCheckResult unavailable(String message) {
            return new DockerCheckResult(false, message == null ? "docker unavailable" : message);
        }
    }
}
