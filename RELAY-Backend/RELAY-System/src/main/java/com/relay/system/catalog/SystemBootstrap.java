package com.relay.system.catalog;

import com.relay.system.config.AuthProperties;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class SystemBootstrap implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final SeedCatalog catalog;
    private final AuthProperties properties;

    private final TenantMenuDefaults menuDefaults;

    public SystemBootstrap(JdbcTemplate jdbc, SeedCatalog catalog, AuthProperties properties, TenantMenuDefaults menuDefaults) {
        this.menuDefaults = menuDefaults;
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.properties = properties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        Long resourceCount = jdbc.queryForObject("SELECT COUNT(*) FROM sys_resource", Long.class);
        if (resourceCount != null && resourceCount == 0) {
            jdbc.batchUpdate(
                    "INSERT IGNORE INTO sys_resource(resource_key,parent_key,realm,resource_type,title,route_key,permission_code,icon,sort_order) VALUES(?,?,?,?,?,?,?,?,?)",
                    catalog.resources().stream().map(resource -> new Object[]{
                            resource.key(), resource.parentKey(), resource.realm(), resource.type(), resource.title(),
                            resource.routeKey(), resource.permissionCode(), resource.icon(), resource.sortOrder()
                    }).toList());
        } else {
            upgradeMenuIcons();
        }
        jdbc.update("""
            INSERT IGNORE INTO sys_resource(resource_key,parent_key,realm,resource_type,title,permission_code,icon,sort_order)
            SELECT 'button-home-assistant','page-home','enterprise','BUTTON','使用 AI 助手','home:assistant','star',50
            FROM sys_resource WHERE resource_key='page-home'
            """);
        menuDefaults.upgrade();
        menuDefaults.publishBuiltins(catalog);
        menuDefaults.publishWarehouseTypes(catalog);
        publishActions("account_document_actions_v1", resource ->
                resource.permissionCode().endsWith(":approve") ||
                java.util.Set.of("users:delete","users:resetPassword").contains(resource.permissionCode()));
        publishActions("mdm_delete_actions_v1", resource ->
                resource.realm().equals("enterprise") && resource.permissionCode().endsWith(":delete")
                && !resource.permissionCode().equals("users:delete"));
        seedApprovalDictionary();
        seedMdmDictionaries();
        if (jdbc.update("INSERT IGNORE INTO sys_meta(meta_key,meta_value) VALUES('tenant_assistant_grant',1)") == 1) {
            jdbc.update("""
                INSERT IGNORE INTO sys_tenant_resource(tenant_code,resource_key)
                SELECT tenant_code,'button-home-assistant' FROM sys_tenant_resource WHERE resource_key='page-home'
                """);
            jdbc.update("""
                INSERT IGNORE INTO sys_role_grant(role_id,resource_key)
                SELECT id,'button-home-assistant' FROM sys_role WHERE id=CONCAT(tenant_code,'-admin')
                """);
            jdbc.update("UPDATE sys_meta SET meta_value=meta_value+1 WHERE meta_key='permission_version'");
        }
        Long userCount = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Long.class);
        if (userCount != null && userCount == 0) {
            String password = properties.bootstrapPassword();
            if (password == null || password.length() < 6) {
                throw new IllegalStateException("首次初始化需要 RELAY_BOOTSTRAP_PASSWORD");
            }
            String hash = new BCryptPasswordEncoder(12).encode(password);
            jdbc.update("INSERT INTO sys_user(id,realm,tenant_code,username,name,password_hash,enabled) VALUES(?,?,?,?,?,?,TRUE)",
                    "platform-admin", "platform", "", "admin", "系统管理员", hash);
        }
    }

    // Persist stable state codes in the public dictionary, preserving existing configured labels.
    private void seedApprovalDictionary() {
        if (jdbc.update("INSERT IGNORE INTO sys_meta(meta_key,meta_value) VALUES('approval_status_dictionary_v2',1)") == 0)
            return;
        jdbc.update("INSERT IGNORE INTO sys_dict_type(id,code,name,remark,enabled) VALUES(?,?,?,?,TRUE)",
                java.util.UUID.randomUUID().toString(),"approval_status","审批状态","单据审批状态，供单据列表及筛选使用");
        String typeId=jdbc.queryForObject("SELECT id FROM sys_dict_type WHERE code='approval_status'",String.class);
        jdbc.batchUpdate("INSERT IGNORE INTO sys_dict_item(id,type_id,value,label,sort_order,enabled) VALUES(?,?,?,?,?,TRUE)",
                java.util.List.of(
                        new Object[]{java.util.UUID.randomUUID().toString(),typeId,"DRAFT","草稿",0},
                        new Object[]{java.util.UUID.randomUUID().toString(),typeId,"PENDING","待审批",10},
                        new Object[]{java.util.UUID.randomUUID().toString(),typeId,"IN_REVIEW","审批中",15},
                        new Object[]{java.util.UUID.randomUUID().toString(),typeId,"APPROVED","已审批",20},
                        new Object[]{java.util.UUID.randomUUID().toString(),typeId,"REJECTED","已驳回",30},
                        new Object[]{java.util.UUID.randomUUID().toString(),typeId,"WITHDRAWN","已撤回",40}));
    }

    private void seedMdmDictionaries() {
        if (jdbc.update("INSERT IGNORE INTO sys_meta(meta_key,meta_value) VALUES('mdm_public_dictionary_v1',1)") == 0) return;
        seedDictionary("mdm_status","资料状态",new String[][]{{"ENABLED","已启用"},{"DISABLED","已停用"}});
        seedDictionary("mdm_tax_rate","默认税率",new String[][]{{"13","13%"},{"9","9%"},{"6","6%"},{"3","3%"},{"0","0%"}});
        seedDictionary("mdm_number_period","单据编码日期段",new String[][]{{"MONTH","年月 YYMM"},{"DAY","年月日 YYYYMMDD"},{"YEAR","年份 YYYY"},{"NONE","无日期"}});
    }

    private void seedDictionary(String code,String name,String[][] items) {
        jdbc.update("INSERT IGNORE INTO sys_dict_type(id,code,name,remark,enabled) VALUES(?,?,?,?,TRUE)",
                java.util.UUID.randomUUID().toString(),code,name,"基础资料使用");
        String typeId=jdbc.queryForObject("SELECT id FROM sys_dict_type WHERE code=?",String.class,code);
        var rows=new java.util.ArrayList<Object[]>();
        for(int i=0;i<items.length;i++) rows.add(new Object[]{java.util.UUID.randomUUID().toString(),typeId,items[i][0],items[i][1],(i+1)*10});
        jdbc.batchUpdate("INSERT IGNORE INTO sys_dict_item(id,type_id,value,label,sort_order,enabled) VALUES(?,?,?,?,?,TRUE)",rows);
    }

    // Install the new built-in actions once for existing databases and publish them to tenants.
    private void publishActions(String marker,java.util.function.Predicate<SeedCatalog.SeedResource> selected) {
        if (jdbc.update("INSERT IGNORE INTO sys_meta(meta_key,meta_value) VALUES(?,1)",marker) == 0)
            return;
        var actions = catalog.resources().stream().filter(resource -> "BUTTON".equals(resource.type()) &&
                resource.permissionCode()!=null && selected.test(resource)).toList();
        if (actions.isEmpty()) return;
        jdbc.batchUpdate("""
                INSERT IGNORE INTO sys_resource(resource_key,parent_key,realm,resource_type,title,route_key,permission_code,icon,sort_order)
                SELECT ?,?,?,?,?,?,?,?,? FROM sys_resource WHERE resource_key=? AND realm='enterprise' AND resource_type='PAGE'
                """,actions.stream().map(r -> new Object[]{r.key(),r.parentKey(),r.realm(),r.type(),r.title(),
                r.routeKey(),r.permissionCode(),r.icon(),r.sortOrder(),r.parentKey()}).toList());

        String placeholders=String.join(",",java.util.Collections.nCopies(actions.size(),"?"));
        Object[] keys=actions.stream().map(SeedCatalog.SeedResource::key).toArray();
        jdbc.update("""
                INSERT IGNORE INTO sys_resource_publication(resource_key,scope_mode)
                SELECT r.resource_key,'ALL' FROM sys_resource r WHERE r.resource_key IN (
                """ + placeholders + """
                ) AND NOT EXISTS (SELECT 1 FROM sys_audit_log a WHERE a.action='RESOURCE_TENANTS_SAVE' AND a.target=r.resource_key)
                """,keys);
        jdbc.update("""
                INSERT IGNORE INTO sys_tenant_resource(tenant_code,resource_key)
                SELECT t.code,p.resource_key FROM sys_tenant t CROSS JOIN sys_resource_publication p
                WHERE p.scope_mode='ALL' AND p.resource_key IN (
                """ + placeholders + ")",keys);
        jdbc.update("""
                INSERT IGNORE INTO sys_role_grant(role_id,resource_key)
                SELECT r.id,tr.resource_key FROM sys_tenant_resource tr JOIN sys_role r
                ON r.tenant_code=tr.tenant_code AND r.id=CONCAT(tr.tenant_code,'-admin')
                WHERE tr.resource_key IN (
                """ + placeholders + ")",keys);
        jdbc.update("INSERT INTO sys_meta(meta_key,meta_value) VALUES('permission_version',1) ON DUPLICATE KEY UPDATE meta_value=meta_value+1");
    }

    // Migrate V1.7.2 defaults once. Never replace icons saved through menu management.
    private void upgradeMenuIcons() {
        var draft = catalog.resources().stream().filter(r -> "tenantDrafts".equals(r.routeKey())).findFirst().orElseThrow();
        int inserted = jdbc.update("""
                INSERT IGNORE INTO sys_resource(resource_key,parent_key,realm,resource_type,title,route_key,permission_code,icon,sort_order)
                SELECT ?,?,?,?,?,?,?,?,? FROM sys_resource WHERE resource_key=?
                """, draft.key(),draft.parentKey(),draft.realm(),draft.type(),draft.title(),draft.routeKey(),
                draft.permissionCode(),draft.icon(),draft.sortOrder(),draft.parentKey());
        if (inserted == 0) return;
        var defaults = new java.util.HashMap<String,String>();
        catalog.resources().forEach(r -> defaults.put(r.key(), r.icon()));
        var legacy = java.util.Set.of("", "House","ShoppingCart","TrendCharts","Box","Wallet","DataAnalysis",
                "Operation","Setting","Collection","Grid");
        var keys = jdbc.queryForList("SELECT resource_key,icon FROM sys_resource WHERE version=1").stream()
                .filter(row -> legacy.contains(row.get("icon")))
                .map(row -> (String) row.get("resource_key")).filter(defaults::containsKey).toList();
        if (keys.isEmpty()) return;
        var params = new java.util.ArrayList<String>();
        keys.forEach(key -> { params.add(key); params.add(defaults.get(key)); });
        params.addAll(keys);
        String cases = " WHEN ? THEN ?".repeat(keys.size());
        String placeholders = String.join(",", java.util.Collections.nCopies(keys.size(), "?"));
        jdbc.update("UPDATE sys_resource SET icon=CASE resource_key" + cases +
                " ELSE icon END, version=version+1 WHERE version=1 AND resource_key IN (" + placeholders + ")",
                params.toArray());
    }
}
