-- HaoyiDa extension: period operating expenses (manual registration only).
-- Distinct from per-sales-out direct contribution costs in jsh_haoyida_order_cost.
CREATE TABLE IF NOT EXISTS `jsh_haoyida_operating_expense` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `expense_date` DATE NOT NULL,
  `category` VARCHAR(32) NOT NULL,
  `amount` DECIMAL(24,6) NOT NULL,
  `remark` VARCHAR(200) NULL,
  `enabled` TINYINT NOT NULL DEFAULT 1,
  `created_by` BIGINT NULL,
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_hyd_opexp_date` (`tenant_id`, `expense_date`, `category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
