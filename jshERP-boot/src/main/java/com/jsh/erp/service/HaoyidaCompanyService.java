package com.jsh.erp.service;

import com.jsh.erp.exception.BusinessRunTimeException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Multi-company foundation: company master, document attribution and per-session
 * active-company selection. The shared warehouse/stock pool stays untouched
 * (tenant_id + depot_id + material_id remains shared).
 */
@Service
public class HaoyidaCompanyService {

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private RedisService redisService;

    public List<Map<String, Object>> list(Long tenantId) {
        return jdbcTemplate.queryForList(
                "SELECT id, tenant_id AS tenantId, company_code AS companyCode, company_name AS companyName, " +
                        "contact, phone, address, logo_path AS logoPath, is_default AS isDefault, enabled, " +
                        "created_by AS createdBy, created_at AS createdAt, updated_at AS updatedAt " +
                        "FROM jsh_haoyida_company WHERE tenant_id=? ORDER BY is_default DESC, id",
                tenantId);
    }

    public Long defaultCompanyId(Long tenantId) {
        List<Long> ids = jdbcTemplate.query(
                "SELECT id FROM jsh_haoyida_company WHERE tenant_id=? AND is_default=1 AND enabled=1 ORDER BY id LIMIT 1",
                new Object[]{tenantId}, (rs, rowNum) -> rs.getLong(1));
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("未找到启用的默认公司，请先在公司主档设置默认公司");
        }
        return ids.get(0);
    }

    /**
     * Resolve the document company from a trusted optional request header;
     * fall back to the session selection then default. Tenant admins may use any
     * enabled company; other users need a company grant (default is always open).
     */
    public Long resolveCompanyId(Long tenantId, HttpServletRequest request) {
        String header = request == null ? null : request.getHeader("X-Haoyida-Company-Id");
        if (header == null || header.trim().isEmpty()) {
            return activeCompanyId(tenantId, request);
        }
        Long companyId;
        try {
            companyId = Long.valueOf(header.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("X-Haoyida-Company-Id 格式错误");
        }
        Number count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM jsh_haoyida_company WHERE tenant_id=? AND id=? AND enabled=1",
                Number.class, tenantId, companyId);
        if (count == null || count.intValue() == 0) {
            throw new IllegalArgumentException("公司不存在、已停用或不属于当前租户");
        }
        Long sessionUserId = sessionUserId(request);
        if (!isTenantAdminSession(tenantId, request)
                && !hasCompanyGrant(tenantId, sessionUserId, companyId)
                && !companyId.equals(defaultCompanyId(tenantId))) {
            throw new BusinessRunTimeException(403, "无权使用该公司：未分配该公司权限");
        }
        return companyId;
    }

    /**
     * Current-company context: optional X-Haoyida-Company-Id header wins, then a
     * per-session selection stored in the native Redis token hash, then default.
     */
    public Long activeCompanyId(Long tenantId, HttpServletRequest request) {
        if (request != null) {
            Object selected = redisService.getObjectFromSessionByKey(request, "haoyidaCompanyId");
            if (selected != null) {
                try {
                    Long companyId = Long.valueOf(selected.toString());
                    Long sessionUserId = sessionUserId(request);
                    boolean allowed = isTenantAdminSession(tenantId, request)
                            || hasCompanyGrant(tenantId, sessionUserId, companyId)
                            || companyId.equals(defaultCompanyId(tenantId));
                    if (allowed && isEnabledCompany(tenantId, companyId)) {
                        return companyId;
                    }
                } catch (NumberFormatException ignored) {
                    // Stale/malformed selection falls back to the tenant default.
                }
            }
        }
        return defaultCompanyId(tenantId);
    }

    private Long sessionUserId(HttpServletRequest request) {
        if (request == null) return null;
        Object value = redisService.getObjectFromSessionByKey(request, "userId");
        if (value == null) return null;
        try {
            return Long.valueOf(value.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean hasCompanyGrant(Long tenantId, Long userId, Long companyId) {
        if (userId == null || companyId == null) return false;
        Number count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM jsh_haoyida_user_company WHERE tenant_id=? AND user_id=? AND company_id=?",
                Number.class, tenantId, userId, companyId);
        return count != null && count.intValue() > 0;
    }

    public List<Map<String, Object>> availableCompanies(Long tenantId, HttpServletRequest request) {
        List<Map<String, Object>> all = list(tenantId);
        Long userId = sessionUserId(request);
        boolean admin = isTenantAdminSession(tenantId, request);
        List<Long> grants = new java.util.ArrayList<>();
        if (!admin && userId != null) {
            grants = jdbcTemplate.query(
                    "SELECT company_id FROM jsh_haoyida_user_company WHERE tenant_id=? AND user_id=?",
                    new Object[]{tenantId, userId}, (rs, rowNum) -> rs.getLong(1));
        }
        Long defaultId = defaultCompanyId(tenantId);
        List<Map<String, Object>> result = new java.util.ArrayList<>();
        for (Map<String, Object> row : all) {
            Long cid = ((Number) row.get("id")).longValue();
            if (row.get("enabled") instanceof Number && ((Number) row.get("enabled")).intValue() == 1
                    && (admin || cid.equals(defaultId) || grants.contains(cid))) {
                result.add(row);
            }
        }
        return result;
    }

    /**
     * Only the tenant owner (user.id == user.tenantId) may use a request-header
     * company override or have a session-level company selection honored, until a
     * proper company-membership model exists.
     */
    private boolean isTenantAdminSession(Long tenantId, HttpServletRequest request) {
        if (request == null) return false;
        Object userIdObj = redisService.getObjectFromSessionByKey(request, "userId");
        if (userIdObj == null) return false;
        try {
            long userId = Long.parseLong(userIdObj.toString());
            if (tenantId == null || userId != tenantId.longValue()) return false;
            List<Long> ids = jdbcTemplate.query(
                    "SELECT id FROM jsh_user WHERE id=? AND tenant_id=? AND status=0 AND IFNULL(delete_flag,'0')<>'1'",
                    new Object[]{userId, tenantId}, (rs, rowNum) -> rs.getLong(1));
            return !ids.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    public Map<String, Object> activeCompanyInfo(Long tenantId, HttpServletRequest request) {
        Long companyId = activeCompanyId(tenantId, request);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id AS companyId, company_code AS companyCode, company_name AS companyName, " +
                        "is_default AS isDefault FROM jsh_haoyida_company WHERE tenant_id=? AND id=?",
                tenantId, companyId);
        Map<String, Object> result = rows.isEmpty() ? new LinkedHashMap<>() : new LinkedHashMap<>(rows.get(0));
        result.put("companyId", companyId);
        return result;
    }

    public Long documentCompanyId(Long tenantId, Long headId) {
        if (tenantId == null || headId == null) return null;
        List<Long> ids = jdbcTemplate.query(
                "SELECT company_id FROM jsh_depot_head WHERE tenant_id=? AND id=?",
                new Object[]{tenantId, headId}, (rs, rowNum) -> {
                    long id = rs.getLong(1);
                    return rs.wasNull() ? null : id;
                });
        return ids.isEmpty() ? null : ids.get(0);
    }

    /**
     * Native linkNumber links an outbound/return to an order or another document.
     * With company-scoped accounting such a link must stay inside the same company.
     */
    public void requireLinkSameCompany(Long tenantId, Long companyId, String linkNumber) {
        if (tenantId == null || companyId == null || linkNumber == null || linkNumber.trim().isEmpty()) {
            return;
        }
        List<Long> linkedCompanyIds = jdbcTemplate.query(
                "SELECT company_id FROM jsh_depot_head WHERE tenant_id=? AND number=? " +
                        "AND IFNULL(delete_flag,'0')<>'1' ORDER BY id LIMIT 1",
                new Object[]{tenantId, linkNumber.trim()}, (rs, rowNum) -> {
                    long id = rs.getLong(1);
                    return rs.wasNull() ? null : id;
                });
        if (!linkedCompanyIds.isEmpty() && linkedCompanyIds.get(0) != null
                && !companyId.equals(linkedCompanyIds.get(0))) {
            throw new BusinessRunTimeException(400, "关联单据不属于当前公司，不能跨公司关联");
        }
    }

    public Map<String, Object> selectCompany(Long tenantId, HttpServletRequest request, Long companyId) {
        if (companyId == null) {
            throw new IllegalArgumentException("companyId 不能为空");
        }
        if (!isEnabledCompany(tenantId, companyId)) {
            throw new IllegalArgumentException("公司不存在、已停用或不属于当前租户");
        }
        Long userId = sessionUserId(request);
        if (userId == null) {
            throw new BusinessRunTimeException(403, "未登录或会话无效，无法切换公司");
        }
        boolean admin = isTenantAdminSession(tenantId, request);
        if (!admin && !hasCompanyGrant(tenantId, userId, companyId)
                && !companyId.equals(defaultCompanyId(tenantId))) {
            throw new BusinessRunTimeException(403, "无权使用该公司：未分配该公司权限");
        }
        String token = request == null ? null : request.getHeader("X-Access-Token");
        if (token == null || token.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少登录会话，无法切换公司");
        }
        redisService.storageObjectBySession(token.trim(), "haoyidaCompanyId", companyId);
        return activeCompanyInfo(tenantId, request);
    }

    public List<Map<String, Object>> members(Long tenantId) {
        List<Map<String, Object>> users = jdbcTemplate.queryForList(
                "SELECT id AS userId, login_name AS loginName, username, status " +
                        "FROM jsh_user WHERE tenant_id=? AND IFNULL(delete_flag,'0')<>'1' " +
                        "AND id<>tenant_id ORDER BY id", tenantId);
        for (Map<String, Object> user : users) {
            Long uid = ((Number) user.get("userId")).longValue();
            List<Long> ids = jdbcTemplate.query(
                    "SELECT company_id FROM jsh_haoyida_user_company WHERE tenant_id=? AND user_id=? ORDER BY company_id",
                    new Object[]{tenantId, uid}, (rs, rowNum) -> rs.getLong(1));
            user.put("companyIds", ids);
        }
        return users;
    }

    @Transactional
    public void saveMemberCompanies(Long tenantId, Long adminUserId, Long userId, List<Long> companyIds) {
        if (userId == null) {
            throw new IllegalArgumentException("userId 不能为空");
        }
        Number userCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM jsh_user WHERE id=? AND tenant_id=? AND IFNULL(delete_flag,'0')<>'1'",
                Number.class, userId, tenantId);
        if (userCount == null || userCount.intValue() == 0) {
            throw new IllegalArgumentException("用户不存在或不属于当前租户");
        }
        if (userId.equals(tenantId)) {
            throw new IllegalArgumentException("租户管理员默认拥有全部公司权限，无需配置成员授权");
        }
        if (companyIds != null) {
            for (Long cid : companyIds) {
                if (cid == null || !isEnabledCompany(tenantId, cid)) {
                    throw new IllegalArgumentException("公司不存在、已停用或不属于当前租户");
                }
            }
        }
        jdbcTemplate.update("DELETE FROM jsh_haoyida_user_company WHERE tenant_id=? AND user_id=?", tenantId, userId);
        if (companyIds != null) {
            for (Long cid : companyIds) {
                jdbcTemplate.update(
                        "INSERT IGNORE INTO jsh_haoyida_user_company (tenant_id, user_id, company_id, created_by) VALUES (?,?,?,?)",
                        tenantId, userId, cid, adminUserId);
            }
        }
    }

    private boolean isEnabledCompany(Long tenantId, Long companyId) {
        Number count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM jsh_haoyida_company WHERE tenant_id=? AND id=? AND enabled=1",
                Number.class, tenantId, companyId);
        return count != null && count.intValue() > 0;
    }

    public void assignDocumentCompany(Long tenantId, Long headId, HttpServletRequest request) {
        Long companyId = resolveCompanyId(tenantId, request);
        int updated = jdbcTemplate.update(
                "UPDATE jsh_depot_head SET company_id=? WHERE id=? AND tenant_id=?",
                companyId, headId, tenantId);
        if (updated == 0) {
            throw new IllegalArgumentException("单据不存在或不属于当前租户，无法归属公司");
        }
    }

    public void assignAccountHeadCompany(Long tenantId, Long headId, HttpServletRequest request) {
        Long companyId = resolveCompanyId(tenantId, request);
        int updated = jdbcTemplate.update(
                "UPDATE jsh_account_head SET company_id=? WHERE id=? AND tenant_id=?",
                companyId, headId, tenantId);
        if (updated == 0) {
            throw new IllegalArgumentException("财务单据不存在或不属于当前租户，无法归属公司");
        }
    }

    @Transactional
    public Map<String, Object> save(Long tenantId, Long userId, Long id, String companyCode,
                                    String companyName, String contact, String phone, String address,
                                    String logoPath, Integer enabled, Integer isDefault) {
        companyCode = companyCode == null ? "" : companyCode.trim();
        companyName = companyName == null ? "" : companyName.trim();
        if (companyCode.isEmpty() || companyCode.length() > 32) {
            throw new IllegalArgumentException("companyCode 不能为空且不超过32个字符");
        }
        if (companyName.isEmpty() || companyName.length() > 100) {
            throw new IllegalArgumentException("companyName 不能为空且不超过100个字符");
        }
        if (exceeds(contact, 100) || exceeds(phone, 50) || exceeds(address, 200) || exceeds(logoPath, 255)) {
            throw new IllegalArgumentException("公司联系信息或Logo路径过长");
        }
        enabled = enabled == null ? 1 : enabled;
        isDefault = isDefault == null ? 0 : isDefault;
        if ((enabled != 0 && enabled != 1) || (isDefault != 0 && isDefault != 1)) {
            throw new IllegalArgumentException("enabled/isDefault 只能是0或1");
        }
        if (isDefault == 1 && enabled == 0) {
            throw new IllegalArgumentException("默认公司必须启用");
        }
        Map<String, Object> existing = null;
        if (id != null) {
            List<Map<String, Object>> found = jdbcTemplate.queryForList(
                    "SELECT id, company_code, is_default, enabled FROM jsh_haoyida_company WHERE tenant_id=? AND id=?",
                    tenantId, id);
            if (found.isEmpty()) {
                throw new IllegalArgumentException("公司不存在或不属于当前租户");
            }
            existing = found.get(0);
            if (((Number) existing.get("is_default")).intValue() == 1 && isDefault == 0) {
                throw new IllegalArgumentException("请通过将另一家公司设为默认来切换默认公司");
            }
        }
        String duplicateSql = "SELECT COUNT(*) FROM jsh_haoyida_company WHERE tenant_id=? AND company_code=?"
                + (id == null ? "" : " AND id<>?");
        Number duplicateCount = id == null
                ? jdbcTemplate.queryForObject(duplicateSql, Number.class, tenantId, companyCode)
                : jdbcTemplate.queryForObject(duplicateSql, Number.class, tenantId, companyCode, id);
        if (duplicateCount.intValue() > 0) {
            throw new IllegalArgumentException("公司编码已存在");
        }
        try {
            if (isDefault == 1) {
                jdbcTemplate.update("UPDATE jsh_haoyida_company SET is_default=0 WHERE tenant_id=? AND is_default=1", tenantId);
            }
            if (id == null) {
                Number total = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM jsh_haoyida_company WHERE tenant_id=?", Number.class, tenantId);
                if (total.intValue() == 0) {
                    isDefault = 1;
                }
                jdbcTemplate.update(
                        "INSERT INTO jsh_haoyida_company " +
                                "(tenant_id, company_code, company_name, contact, phone, address, logo_path, is_default, enabled, created_by) " +
                                "VALUES (?,?,?,?,?,?,?,?,?,?)",
                        tenantId, companyCode, companyName, contact, phone, address, logoPath, isDefault, enabled, userId);
                id = jdbcTemplate.queryForObject(
                        "SELECT id FROM jsh_haoyida_company WHERE tenant_id=? AND company_code=?",
                        Long.class, tenantId, companyCode);
            } else {
                jdbcTemplate.update(
                        "UPDATE jsh_haoyida_company SET company_code=?, company_name=?, contact=?, phone=?, " +
                                "address=?, logo_path=?, is_default=?, enabled=? WHERE tenant_id=? AND id=?",
                        companyCode, companyName, contact, phone, address, logoPath, isDefault, enabled, tenantId, id);
            }
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("公司编码已存在");
        }
        return jdbcTemplate.queryForMap(
                "SELECT id, tenant_id AS tenantId, company_code AS companyCode, company_name AS companyName, " +
                        "contact, phone, address, logo_path AS logoPath, is_default AS isDefault, enabled, " +
                        "created_by AS createdBy, created_at AS createdAt, updated_at AS updatedAt " +
                        "FROM jsh_haoyida_company WHERE tenant_id=? AND id=?",
                tenantId, id);
    }

    private boolean exceeds(String value, int max) {
        return value != null && value.length() > max;
    }
}
