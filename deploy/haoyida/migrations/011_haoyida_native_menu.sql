-- Add "耗易达扩展 → 耗易达工作台" to the native left menu as an iframe tab.
-- Visible only for the tenant admin role (RoleFunctions key_id='10', tenant_id NULL);
-- test123 role17 is intentionally not granted this menu.
START TRANSACTION;
INSERT INTO jsh_function (number,name,parent_number,url,component,state,sort,enabled,type,icon,delete_flag)
SELECT '0900','耗易达扩展','0','/haoyida','/layouts/TabLayout',0,'0580',1,'电脑版','appstore','0'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM jsh_function WHERE number='0900');
SET @topid=(SELECT id FROM jsh_function WHERE number='0900' LIMIT 1);
INSERT INTO jsh_function (number,name,parent_number,url,component,state,sort,enabled,type,icon,delete_flag)
SELECT '090001','耗易达工作台','0900','/haoyida/workbench/embed','/layouts/IframePageView',0,'0581',1,'电脑版','profile','0'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM jsh_function WHERE number='090001');
SET @childid=(SELECT id FROM jsh_function WHERE number='090001' LIMIT 1);
UPDATE jsh_user_business
SET value=CONCAT(value,'[',@topid,'][',@childid,']')
WHERE type='RoleFunctions' AND key_id='10' AND tenant_id IS NULL
  AND value NOT LIKE CONCAT('%[',@topid,']%');
COMMIT;

-- The SPA route is /haoyida/workbench/embed (refresh-safe under nginx try_files).
-- Native IframePageView transforms it to
-- /haoyida/workbench/workbench.html?t=embed, which must exist as a tiny redirect
-- to /jshERP-boot/haoyida-admin.html. Install deploy/haoyida/frontend-haoyida/workbench.html at:
--   /opt/huaxia/frontend/haoyida/workbench/workbench.html
