package com.jsh.erp.service;

import com.jsh.erp.datasource.entities.DepotItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HaoyiDa shared cost-pool maintenance.
 * Native moving-average is per material across all warehouses (no company split).
 * This service only recalculates the native jsh_material_current_stock.current_unit_price
 * from existing native history; it does not recalculate historical depot_item purchase_unit_price.
 */
@Service
public class HaoyidaCostPoolService {

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private DepotItemService depotItemService;
    @Resource
    private SystemConfigService systemConfigService;

    public Map<String, Object> status(Long tenantId) throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("moveAvgPriceFlag", systemConfigService.getMoveAvgPriceFlag());
        result.put("granularity", "per-material-across-all-warehouses");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT m.id AS materialId, m.name AS materialName, me.bar_code AS barCode, " +
                        "me.purchase_decimal AS purchaseDecimal, mcs.depot_id AS depotId, " +
                        "mcs.current_number AS currentNumber, mcs.current_unit_price AS currentUnitPrice " +
                        "FROM jsh_material m " +
                        "LEFT JOIN jsh_material_extend me ON me.material_id=m.id AND me.default_flag='1' " +
                        "LEFT JOIN jsh_material_current_stock mcs ON mcs.material_id=m.id AND mcs.tenant_id=m.tenant_id " +
                        "WHERE m.tenant_id=? AND IFNULL(m.delete_flag,'0')<>'1' " +
                        "ORDER BY m.id, mcs.depot_id", tenantId);
        List<Long> nullPriceMaterials = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Long materialId = ((Number) row.get("materialId")).longValue();
            if (row.get("currentUnitPrice") == null && !nullPriceMaterials.contains(materialId)) {
                nullPriceMaterials.add(materialId);
            }
        }
        result.put("rows", rows);
        result.put("rowCount", rows.size());
        result.put("nullCurrentUnitPriceMaterialIds", nullPriceMaterials);
        result.put("note", "current_unit_price is recalculated from native details; historical sale costs are not rewritten");
        return result;
    }

    public Map<String, Object> recalculateCurrentUnitPrices(Long tenantId) throws Exception {
        List<Long> materialIds = jdbcTemplate.queryForList(
                "SELECT id FROM jsh_material WHERE tenant_id=? AND IFNULL(delete_flag,'0')<>'1' ORDER BY id",
                Long.class, tenantId);
        List<Map<String, Object>> errors = new ArrayList<>();
        int succeeded = 0;
        for (Long materialId : materialIds) {
            try {
                DepotItem stub = new DepotItem();
                stub.setMaterialId(materialId);
                depotItemService.updateCurrentUnitPrice(stub);
                succeeded++;
            } catch (Exception e) {
                Map<String, Object> error = new LinkedHashMap<>();
                error.put("materialId", materialId);
                error.put("message", e.getMessage());
                errors.add(error);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("materialCount", materialIds.size());
        result.put("succeeded", succeeded);
        result.put("errors", errors);
        result.put("status", status(tenantId));
        return result;
    }
}
