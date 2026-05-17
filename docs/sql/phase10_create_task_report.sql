-- Phase 10 migration for existing databases.
-- If this script is executed repeatedly, duplicate table/index errors may appear.
-- Please verify schema manually before re-running.

USE `agent_eval_platform`;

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
