-- Make customer price agreements company-specific (multi-company independent pricing).
-- Existing rows belong to the current default company. No shared stock change.
ALTER TABLE `jsh_haoyida_customer_price` ADD COLUMN `company_id` BIGINT NULL AFTER `tenant_id`;

UPDATE `jsh_haoyida_customer_price` p
JOIN `jsh_haoyida_company` c
  ON c.tenant_id = p.tenant_id AND c.is_default = 1 AND c.enabled = 1
SET p.company_id = c.id
WHERE p.company_id IS NULL;

ALTER TABLE `jsh_haoyida_customer_price` MODIFY `company_id` BIGINT NOT NULL;
ALTER TABLE `jsh_haoyida_customer_price`
  DROP INDEX `uq_hyd_customer_price`,
  DROP INDEX `idx_hyd_customer_price_lookup`,
  ADD UNIQUE KEY `uq_hyd_customer_price` (`tenant_id`,`company_id`,`customer_id`,`material_id`,`uom`),
  ADD KEY `idx_hyd_customer_price_lookup` (`tenant_id`,`company_id`,`customer_id`,`material_id`,`uom`);
