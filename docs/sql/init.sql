CREATE DATABASE IF NOT EXISTS `agent_eval_platform` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE `agent_eval_platform`;

CREATE TABLE IF NOT EXISTS `user` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `username` VARCHAR(64) NOT NULL,
    `password_hash` VARCHAR(255) NOT NULL,
    `role` VARCHAR(32) NOT NULL DEFAULT 'USER',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `deleted` TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `agent_task` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL,
    `request_id` VARCHAR(64) NOT NULL,
    `repo_url` VARCHAR(512) NOT NULL,
    `branch_name` VARCHAR(128) NOT NULL,
    `task_type` VARCHAR(64) NOT NULL,
    `status` VARCHAR(32) NOT NULL,
    `error_message` VARCHAR(1000) DEFAULT NULL,
    `version` INT NOT NULL DEFAULT 0,
    `worker_id` VARCHAR(128) DEFAULT NULL,
    `lease_until` DATETIME DEFAULT NULL,
    `heartbeat_at` DATETIME DEFAULT NULL,
    `attempt_count` INT NOT NULL DEFAULT 0,
    `max_attempts` INT NOT NULL DEFAULT 3,
    `last_error` VARCHAR(1000) DEFAULT NULL,
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `started_at` DATETIME DEFAULT NULL,
    `finished_at` DATETIME DEFAULT NULL,
    `deleted` TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_request` (`user_id`, `request_id`),
    KEY `idx_status_created_at` (`status`, `created_at`),
    KEY `idx_user_status` (`user_id`, `status`),
    KEY `idx_worker_lease` (`worker_id`, `lease_until`),
    KEY `idx_status_lease` (`status`, `lease_until`),
    KEY `idx_status_worker` (`status`, `worker_id`),
    KEY `idx_status_attempt` (`status`, `attempt_count`, `max_attempts`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `outbox_message` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `message_id` VARCHAR(64) NOT NULL,
    `aggregate_type` VARCHAR(64) NOT NULL,
    `aggregate_id` BIGINT NOT NULL,
    `event_type` VARCHAR(64) NOT NULL,
    `payload` TEXT NOT NULL,
    `status` VARCHAR(32) NOT NULL,
    `retry_count` INT NOT NULL DEFAULT 0,
    `max_retry` INT NOT NULL DEFAULT 5,
    `next_retry_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `sent_at` DATETIME DEFAULT NULL,
    `error_message` VARCHAR(1000) DEFAULT NULL,
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `deleted` TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_outbox_message_id` (`message_id`),
    KEY `idx_status_next_retry` (`status`, `next_retry_at`),
    KEY `idx_aggregate` (`aggregate_type`, `aggregate_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `task_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `task_id` BIGINT NOT NULL,
    `user_id` BIGINT NOT NULL,
    `level` VARCHAR(16) NOT NULL,
    `event_type` VARCHAR(64) NOT NULL,
    `message` VARCHAR(2000) NOT NULL,
    `worker_id` VARCHAR(128) DEFAULT NULL,
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `deleted` TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    KEY `idx_task_id_id` (`task_id`, `id`),
    KEY `idx_user_task` (`user_id`, `task_id`),
    KEY `idx_task_created_at` (`task_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `task_event_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `task_id` BIGINT NOT NULL,
    `user_id` BIGINT DEFAULT NULL,
    `event` VARCHAR(64) NOT NULL,
    `from_status` VARCHAR(32) DEFAULT NULL,
    `to_status` VARCHAR(32) DEFAULT NULL,
    `worker_id` VARCHAR(128) DEFAULT NULL,
    `reason` VARCHAR(1000) DEFAULT NULL,
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `deleted` TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    KEY `idx_task_id_id` (`task_id`, `id`),
    KEY `idx_task_event` (`task_id`, `event`),
    KEY `idx_status_transition` (`from_status`, `to_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `task_report` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `task_id` BIGINT NOT NULL,
    `user_id` BIGINT NOT NULL,
    `request_id` VARCHAR(64) NOT NULL,
    `task_status` VARCHAR(32) NOT NULL,
    `summary` VARCHAR(1000) DEFAULT NULL,
    `agent_mode` VARCHAR(64) DEFAULT NULL,
    `worker_id` VARCHAR(128) DEFAULT NULL,
    `duration_ms` BIGINT DEFAULT NULL,
    `started_at` DATETIME DEFAULT NULL,
    `finished_at` DATETIME DEFAULT NULL,
    `total_log_count` INT NOT NULL DEFAULT 0,
    `stdout_count` INT NOT NULL DEFAULT 0,
    `stderr_count` INT NOT NULL DEFAULT 0,
    `error_count` INT NOT NULL DEFAULT 0,
    `warn_count` INT NOT NULL DEFAULT 0,
    `last_error_message` VARCHAR(1000) DEFAULT NULL,
    `report_json` TEXT DEFAULT NULL,
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `deleted` TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_task_report_task` (`task_id`),
    KEY `idx_user_created_at` (`user_id`, `created_at`),
    KEY `idx_user_status` (`user_id`, `task_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
