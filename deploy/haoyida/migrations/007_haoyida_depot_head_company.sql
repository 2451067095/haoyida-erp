-- Multi-company phase 2: attribute document headers to a company.
-- Shared inventory (jsh_material_current_stock) and warehouse masters are NOT changed.
ALTER TABLE `jsh_depot_head` ADD COLUMN `company_id` BIGINT NULL;

UPDATE `jsh_depot_head` h
JOIN `jsh_haoyida_company` c
  ON c.tenant_id = h.tenant_id AND c.is_default = 1 AND c.enabled = 1
SET h.company_id = c.id
WHERE h.company_id IS NULL;

CREATE INDEX `idx_hyd_depot_head_company` ON `jsh_depot_head` (`tenant_id`, `company_id`);
