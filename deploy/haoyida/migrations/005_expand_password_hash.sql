-- HaoyiDa: allow PBKDF2 password hashes (native column was VARCHAR(50)).
-- Legacy MD5 values remain valid; no value is rewritten by this DDL.
ALTER TABLE `jsh_user` MODIFY COLUMN `password` VARCHAR(255) NULL DEFAULT NULL;
