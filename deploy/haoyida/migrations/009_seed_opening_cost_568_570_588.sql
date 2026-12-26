-- Business-confirmed provisional opening cost basis (2026-12-26):
-- 568=11, 570=8, 588=11, i.e. the product master's purchase price.
-- Only fill the three stocked materials that have no opening stock/cost basis yet.
-- Do not change current stock quantities.
UPDATE jsh_material_extend me
JOIN jsh_material m ON m.id = me.material_id
SET me.initial_cost_price = me.purchase_decimal
WHERE m.tenant_id = 63
  AND m.id IN (568, 570, 588)
  AND me.default_flag = '1'
  AND me.initial_cost_price IS NULL;

INSERT INTO jsh_material_initial_stock
  (material_id, depot_id, number, tenant_id, delete_flag)
SELECT mcs.material_id, mcs.depot_id, mcs.current_number, mcs.tenant_id, '0'
FROM jsh_material_current_stock mcs
WHERE mcs.tenant_id = 63
  AND mcs.material_id IN (568, 570, 588)
  AND mcs.current_number > 0
  AND IFNULL(mcs.delete_flag, '0') <> '1'
  AND NOT EXISTS (
    SELECT 1 FROM jsh_material_initial_stock mis
    WHERE mis.material_id = mcs.material_id
      AND mis.depot_id = mcs.depot_id
      AND mis.tenant_id = mcs.tenant_id
      AND IFNULL(mis.delete_flag, '0') <> '1'
  );
