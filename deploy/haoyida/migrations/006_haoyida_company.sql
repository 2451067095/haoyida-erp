-- HaoyiDa multi-company foundation: company master only.
-- Warehouses and jsh_material_current_stock stay shared by tenant_id (shared stock pool).
CREATE TABLE IF NOT EXISTS `jsh_haoyida_company` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `company_code` VARCHAR(32) NOT NULL,
  `company_name` VARCHAR(100) NOT NULL,
  `contact` VARCHAR(100) NULL,
  `phone` VARCHAR(50) NULL,
  `address` VARCHAR(200) NULL,
  `logo_path` VARCHAR(255) NULL,
  `is_default` TINYINT NOT NULL DEFAULT 0,
  `enabled` TINYINT NOT NULL DEFAULT 1,
  `created_by` BIGINT NULL,
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_hyd_company_code` (`tenant_id`, `company_code`),
  KEY `idx_hyd_company_default` (`tenant_id`, `is_default`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Seed the current operating company from the native company profile.
-- No document rows are rewritten by this migration.
INSERT IGNORE INTO jsh_haoyida_company
  (tenant_id, company_code, company_name, contact, phone, address, is_default, enabled)
SELECT c.tenant_id, 'DEFAULT', COALESCE(c.company_name, '默认公司'),
       c.company_contacts, c.company_tel, c.company_address, 1, 1
FROM jsh_system_config c
WHERE IFNULL(c.delete_flag,'0')<>'1'
  AND NOT EXISTS (
    SELECT 1 FROM jsh_haoyida_company e
    WHERE e.tenant_id=c.tenant_id AND e.company_code='DEFAULT'
  );
