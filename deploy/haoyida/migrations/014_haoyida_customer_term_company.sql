-- Make customer credit terms company-specific (multi-company independent credit).
-- Existing one term belongs to the current default company. Shared stock is not changed.
ALTER TABLE `jsh_haoyida_customer_term` ADD COLUMN `company_id` BIGINT NULL AFTER `tenant_id`;

UPDATE `jsh_haoyida_customer_term` t
JOIN `jsh_haoyida_company` c
  ON c.tenant_id = t.tenant_id AND c.is_default = 1 AND c.enabled = 1
SET t.company_id = c.id
WHERE t.company_id IS NULL;

ALTER TABLE `jsh_haoyida_customer_term` MODIFY `company_id` BIGINT NOT NULL;
ALTER TABLE `jsh_haoyida_customer_term`
  DROP INDEX `uq_hyd_customer_term`,
  ADD UNIQUE KEY `uq_hyd_customer_term` (`tenant_id`,`company_id`,`customer_id`);
