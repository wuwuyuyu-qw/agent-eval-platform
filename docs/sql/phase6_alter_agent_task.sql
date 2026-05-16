-- Phase 6 migration for existing databases.
-- If columns or indexes already exist, MySQL may return duplicate errors on re-run.
-- In that case, verify schema manually and continue.

USE `agent_eval_platform`;

ALTER TABLE `agent_task`
    ADD COLUMN `worker_id` VARCHAR(128) DEFAULT NULL AFTER `version`,
    ADD COLUMN `lease_until` DATETIME DEFAULT NULL AFTER `worker_id`,
    ADD COLUMN `heartbeat_at` DATETIME DEFAULT NULL AFTER `lease_until`,
    ADD COLUMN `attempt_count` INT NOT NULL DEFAULT 0 AFTER `heartbeat_at`;

ALTER TABLE `agent_task`
    ADD KEY `idx_worker_lease` (`worker_id`, `lease_until`),
    ADD KEY `idx_status_lease` (`status`, `lease_until`);
