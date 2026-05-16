-- Phase 7 migration for existing databases.
-- If this script is executed repeatedly, duplicate table/index errors may appear.
-- Please verify schema manually before re-running.

USE `agent_eval_platform`;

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
