-- Company-scoped manual operating expenses (multi-company).
-- Existing expenses belong to the current default company. Shared stock is not changed.
ALTER TABLE `jsh_haoyida_operating_expense` ADD COLUMN `company_id` BIGINT NULL AFTER `tenant_id`;

UPDATE `jsh_haoyida_operating_expense` e
JOIN `jsh_haoyida_company` c
  ON c.tenant_id = e.tenant_id AND c.is_default = 1 AND c.enabled = 1
SET e.company_id = c.id
WHERE e.company_id IS NULL;

ALTER TABLE `jsh_haoyida_operating_expense` MODIFY `company_id` BIGINT NOT NULL;
CREATE INDEX `idx_hyd_operating_expense_company` ON `jsh_haoyida_operating_expense` (`tenant_id`,`company_id`,`expense_date`);
