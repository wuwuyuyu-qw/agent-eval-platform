-- Phase 14: Agent scheduler core.
-- Incremental migration only. Verify existing columns manually before applying.

USE `agent_eval_platform`;

ALTER TABLE `agent_task`
    ADD COLUMN `max_attempts` INT NOT NULL DEFAULT 3 AFTER `attempt_count`,
    ADD COLUMN `last_error` VARCHAR(1000) DEFAULT NULL AFTER `max_attempts`;

ALTER TABLE `agent_task`
    ADD KEY `idx_status_worker` (`status`, `worker_id`),
    ADD KEY `idx_status_attempt` (`status`, `attempt_count`, `max_attempts`);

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
