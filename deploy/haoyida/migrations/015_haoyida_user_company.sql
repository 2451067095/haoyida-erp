-- Explicit company membership for non-admin users (multi-company authorization).
-- Tenant owner (user.id == user.tenantId) implicitly accesses all enabled companies.
-- Default company remains available to all tenant users for backward compatibility.
CREATE TABLE IF NOT EXISTS `jsh_haoyida_user_company` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `company_id` BIGINT NOT NULL,
  `created_by` BIGINT NULL,
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_hyd_user_company` (`tenant_id`,`user_id`,`company_id`),
  KEY `idx_hyd_user_company_user` (`tenant_id`,`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
