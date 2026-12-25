-- HaoyiDa extension: per-sales-out direct contribution-profit cost records.
-- One row per tenant + sale-out + fixed cost type; update by re-saving.
CREATE TABLE IF NOT EXISTS `jsh_haoyida_order_cost` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `sales_out_id` BIGINT NOT NULL,
  `cost_type` VARCHAR(24) NOT NULL,
  `amount` DECIMAL(24,6) NOT NULL DEFAULT 0,
  `remark` VARCHAR(200) NULL,
  `enabled` TINYINT NOT NULL DEFAULT 1,
  `created_by` BIGINT NULL,
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_hyd_order_cost` (`tenant_id`, `sales_out_id`, `cost_type`),
  KEY `idx_hyd_order_cost_sales` (`tenant_id`, `sales_out_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
