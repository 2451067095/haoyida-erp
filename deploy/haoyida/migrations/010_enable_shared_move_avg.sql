-- Business-confirmed shared cost pool: per-material across all warehouses.
-- Prerequisite: migration009 opening cost/stock basis was applied and admin
-- /haoyida/cost-pool/recalculate confirmed current_unit_price 568=11,570=8,588=11,619=12.
-- This setting changes future sale-out costing; historical depot_item.purchase_unit_price
-- is not rewritten. Native moving-average is already per material across warehouses.
UPDATE jsh_system_config SET move_avg_price_flag='1' WHERE tenant_id=63;
