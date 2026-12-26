-- Multi-company phase 2b: attribute receipt/payment account-head bills to a company.
-- Shared warehouse inventory is NOT changed.
ALTER TABLE `jsh_account_head` ADD COLUMN `company_id` BIGINT NULL;

UPDATE `jsh_account_head` a
JOIN `jsh_haoyida_company` c
  ON c.tenant_id = a.tenant_id AND c.is_default = 1 AND c.enabled = 1
SET a.company_id = c.id
WHERE a.company_id IS NULL;

CREATE INDEX `idx_hyd_account_head_company` ON `jsh_account_head` (`tenant_id`, `company_id`);
