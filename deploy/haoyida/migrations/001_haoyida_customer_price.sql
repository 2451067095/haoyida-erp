-- HaoyiDa extension: explicit customer-specific, UOM-specific sales price.
-- Applied manually in the dev deployment; no direct edits to upstream tables.
CREATE TABLE IF NOT EXISTS `jsh_haoyida_customer_price` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `customer_id` BIGINT NOT NULL,
  `material_id` BIGINT NOT NULL,
  `uom` VARCHAR(50) NOT NULL,
  `price` DECIMAL(24,6) NOT NULL,
  `valid_from` DATE NOT NULL,
  `valid_to` DATE NULL,
  `enabled` TINYINT NOT NULL DEFAULT 1,
  `created_by` BIGINT NULL,
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_hyd_customer_price` (`tenant_id`, `customer_id`, `material_id`, `uom`),
  KEY `idx_hyd_customer_price_lookup` (`tenant_id`, `customer_id`, `material_id`, `uom`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
