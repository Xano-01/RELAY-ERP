package com.relay.system.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;

/** 首次开通的权限基线。授权完成后始终读取实际开放范围与角色授权。 */
@Component
public class TenantMenuDefaults {
    static final Set<String> REQUIRED = Set.of("page-home", "page-access", "button-access-edit");
    private static final Set<String> MASTER = Set.of("master", "productTypes", "attributes", "measures", "singleUnits", "stores", "warehouseTypes", "bankFiles",
            "providers", "supplierTypes", "customers", "clientTypes", "departments", "employees",
            "expenses", "incomes", "methods", "numbering");
    private static final Set<String> CONFIG = Set.of("flow", "settings", "companyMail");
    private final JdbcTemplate jdbc;
    private final Set<String> defaults = new HashSet<>(REQUIRED);

    public TenantMenuDefaults(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        defaults.add("page-logs");
        defaults.add("button-home-assistant");
        defaults.add("button-companyMail-create");
        defaults.add("button-settings-create");
        for (String route : MASTER) {
            defaults.add("page-" + route);
            defaults.add("button-" + route + "-create");
            defaults.add("button-" + route + "-edit");
        }
        for (String route : CONFIG) {
            defaults.add("page-" + route);
            defaults.add("button-" + route + "-edit");
        }
    }

    // 仅选取已注册、启用的管理资源。平台手动限定过范围的项目仍由平台维护。
    List<String> keys() {
        var result = initialResources();
        if (!result.containsAll(REQUIRED)) throw com.relay.system.common.ApiException.bad("请先恢复租户工作台和角色授权入口");
        return result;
    }

    List<String> initialResources() {
        Map<String, String> parents = new java.util.HashMap<>();
        jdbc.query("""
                SELECT r.resource_key, r.parent_key FROM sys_resource r
                JOIN sys_resource p ON p.resource_key=r.parent_key AND p.enabled=TRUE AND p.realm='enterprise'
                LEFT JOIN sys_resource d ON d.resource_key=p.parent_key AND d.enabled=TRUE AND d.realm='enterprise'
                WHERE r.realm='enterprise' AND r.enabled=TRUE AND
                  ((r.resource_type='PAGE' AND p.resource_type='DIRECTORY') OR
                   (r.resource_type='BUTTON' AND p.resource_type='PAGE' AND d.resource_type='DIRECTORY'))
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> parents.put(rs.getString(1),rs.getString(2)));
        Set<String> scoped = new HashSet<>(jdbc.queryForList(
                """
                SELECT DISTINCT a.target FROM sys_audit_log a
                LEFT JOIN sys_resource_publication p ON p.resource_key=a.target
                WHERE a.action='RESOURCE_TENANTS_SAVE' AND (p.scope_mode IS NULL OR p.scope_mode<>'ALL')
                """, String.class));
        var result = new HashSet<>(select(parents, scoped));
        jdbc.query("""
            SELECT s.resource_key, s.scope_mode FROM sys_resource_publication s
            JOIN sys_resource r ON r.resource_key=s.resource_key
            WHERE r.realm='enterprise' AND r.resource_type<>'DIRECTORY'
            """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                if ("ALL".equals(rs.getString(2))) result.add(rs.getString(1));
                else result.remove(rs.getString(1));
            });
        return result.stream().sorted().toList();
    }

    List<String> select(Map<String, String> parents, Set<String> scoped) {
        var keys = new HashSet<>(parents.keySet());
        keys.retainAll(defaults);
        keys.removeIf(k -> !REQUIRED.contains(k) && scoped.contains(k));
        keys.removeIf(key -> key.startsWith("button-") && !keys.contains(parents.get(key)));
        return keys.stream().sorted().toList();
    }

    void apply(String code, List<String> keys) {
        jdbc.batchUpdate("INSERT IGNORE INTO sys_tenant_resource(tenant_code,resource_key) VALUES(?,?)",
                keys.stream().map(key -> new Object[]{code,key}).toList());
        jdbc.batchUpdate("INSERT IGNORE INTO sys_role_grant(role_id,resource_key) VALUES(?,?)",
                keys.stream().map(key -> new Object[]{code + "-admin",key}).toList());
    }

    /** Publish built-in modules for every company, preserving individually configured scopes. */
    void publishBuiltins(SeedCatalog catalog) {
        if (jdbc.update("INSERT IGNORE INTO sys_meta(meta_key,meta_value) VALUES('tenant_builtin_publication_172',1)") == 0)
            return;

        Set<String> builtins = new HashSet<>();
        catalog.resources().stream().filter(resource -> "enterprise".equals(resource.realm()))
                .forEach(resource -> builtins.add(resource.key()));
        builtins.add("button-home-assistant");
        String placeholders = String.join(",", java.util.Collections.nCopies(builtins.size(), "?"));
        jdbc.update("""
                INSERT IGNORE INTO sys_resource_publication(resource_key,scope_mode)
                SELECT r.resource_key,'ALL' FROM sys_resource r
                WHERE r.realm='enterprise' AND r.resource_key IN (
                """ + placeholders + """
                ) AND NOT EXISTS (
                    SELECT 1 FROM sys_audit_log a
                    WHERE a.action='RESOURCE_TENANTS_SAVE' AND a.target=r.resource_key
                )
                """, builtins.toArray());

        // Populate historical tenant/admin mappings for ALL resources. Ordinary role grants stay intact.
        jdbc.update("""
                INSERT IGNORE INTO sys_tenant_resource(tenant_code,resource_key)
                SELECT t.code,r.resource_key FROM sys_tenant t
                CROSS JOIN sys_resource r JOIN sys_resource_publication p ON p.resource_key=r.resource_key
                WHERE r.realm='enterprise' AND r.resource_type<>'DIRECTORY' AND p.scope_mode='ALL'
                """);
        jdbc.update("""
                INSERT IGNORE INTO sys_role_grant(role_id,resource_key)
                SELECT rr.id,tr.resource_key FROM sys_tenant_resource tr
                JOIN sys_role rr ON rr.tenant_code=tr.tenant_code AND rr.id=CONCAT(tr.tenant_code,'-admin')
                JOIN sys_resource r ON r.resource_key=tr.resource_key
                WHERE r.realm='enterprise' AND r.resource_type<>'DIRECTORY'
                """);
        jdbc.update("INSERT INTO sys_meta(meta_key,meta_value) VALUES('permission_version',1) ON DUPLICATE KEY UPDATE meta_value=meta_value+1");
    }

    void publishWarehouseTypes(SeedCatalog catalog) {
        publishMdmPage(catalog, "warehouseTypes", "warehouse_types_menu_v1");
        publishMdmPage(catalog, "singleUnits", "single_units_menu_v1");
        publishMdmPage(catalog, "productTypes", "product_types_menu_v1");
        publishMdmPage(catalog, "attributes", "product_attributes_menu_v1");
    }

    private void publishMdmPage(SeedCatalog catalog, String route, String marker) {
        if (jdbc.update("INSERT IGNORE INTO sys_meta(meta_key,meta_value) VALUES(?,1)", marker) == 0)
            return;
        var resources = catalog.resources().stream()
                .filter(r -> route.equals(r.routeKey()) || ("page-" + route).equals(r.parentKey()))
                .toList();
        for (var resource : resources) {
            jdbc.update("""
                    INSERT IGNORE INTO sys_resource(resource_key,parent_key,realm,resource_type,title,route_key,permission_code,icon,sort_order)
                    SELECT ?,?,?,?,?,?,?,?,? FROM sys_resource WHERE resource_key=?
                    """, resource.key(), resource.parentKey(), resource.realm(), resource.type(), resource.title(),
                    resource.routeKey(), resource.permissionCode(), resource.icon(), resource.sortOrder(), resource.parentKey());
            jdbc.update("""
                    INSERT IGNORE INTO sys_resource_publication(resource_key,scope_mode)
                    SELECT resource_key,'ALL' FROM sys_resource
                    WHERE resource_key=? AND NOT EXISTS (
                        SELECT 1 FROM sys_audit_log WHERE action='RESOURCE_TENANTS_SAVE' AND target=?
                    )
                    """, resource.key(), resource.key());
            jdbc.update("""
                    INSERT IGNORE INTO sys_tenant_resource(tenant_code,resource_key)
                    SELECT t.code,p.resource_key FROM sys_tenant t CROSS JOIN sys_resource_publication p
                    WHERE p.resource_key=? AND p.scope_mode='ALL'
                    """, resource.key());
            jdbc.update("""
                    INSERT IGNORE INTO sys_role_grant(role_id,resource_key)
                    SELECT r.id,tr.resource_key FROM sys_tenant_resource tr
                    JOIN sys_role r ON r.tenant_code=tr.tenant_code AND r.id=CONCAT(tr.tenant_code,'-admin')
                    WHERE tr.resource_key=?
                    """, resource.key());
        }
        jdbc.update("INSERT INTO sys_meta(meta_key,meta_value) VALUES('permission_version',1) ON DUPLICATE KEY UPDATE meta_value=meta_value+1");
    }

    void upgrade() {
        if (jdbc.update("INSERT IGNORE INTO sys_meta(meta_key,meta_value) VALUES('tenant_menu_defaults_172',1)") == 0)
            return;
        int changed = jdbc.update("""
                UPDATE sys_resource SET sort_order=5, version=version+1
                WHERE resource_key='group-enterprise-8' AND sort_order=80
                AND NOT EXISTS (SELECT 1 FROM sys_audit_log WHERE action='RESOURCE_SAVE' AND target='group-enterprise-8')
                """);
        List<String> codes = jdbc.queryForList("""
                SELECT t.code FROM sys_tenant t JOIN sys_role r ON r.tenant_code=t.code
                WHERE r.id=CONCAT(t.code,'-admin') AND r.enabled=TRUE
                """, String.class);
        if (!codes.isEmpty()) {
            List<String> additions;
            try {
                additions = keys();
            } catch (com.relay.system.common.ApiException unavailable) {
                // 旧库若已停用必需页面，保留原范围，系统管理员仍可登录恢复配置。
                jdbc.update("DELETE FROM sys_meta WHERE meta_key='tenant_menu_defaults_172'");
                return;
            }
            for (String code : codes) {
                var open = jdbc.queryForList("SELECT resource_key FROM sys_tenant_resource WHERE tenant_code=?", String.class, code);
                var grants = jdbc.queryForList("SELECT resource_key FROM sys_role_grant WHERE role_id=?", String.class, code+"-admin");
                if (!REQUIRED.equals(Set.copyOf(open)) || !REQUIRED.equals(Set.copyOf(grants))) continue;
                apply(code, additions);
                jdbc.update("""
                    INSERT INTO sys_audit_log(id,realm,tenant_code,user_id,action,target)
                    VALUES(?,'enterprise',?,'system','TENANT_MENU_UPGRADE',?)
                    """, java.util.UUID.randomUUID().toString(), code, code+"-admin");
                changed++;
            }
        }
        if (changed > 0) jdbc.update("INSERT INTO sys_meta(meta_key,meta_value) VALUES('permission_version',1) ON DUPLICATE KEY UPDATE meta_value=meta_value+1");
    }
}
