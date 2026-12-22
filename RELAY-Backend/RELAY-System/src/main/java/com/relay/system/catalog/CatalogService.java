package com.relay.system.catalog;

import com.relay.system.auth.Principal;
import com.relay.system.common.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CatalogService {
    private final JdbcTemplate jdbc;
    private final CatalogMapper mapper;
    private final SeedCatalog seeds;
    private final TenantMenuDefaults defaults;
    private record IdentityKey(String id, String realm, String tenantCode, long version) {}
    private record IdentityAccess(List<String> roles, List<String> roleIds, List<String> menuKeys,
                                  List<String> permissions, List<MenuGroup> menus, List<Resource> resources) {}
    private final Map<IdentityKey, IdentityAccess> identityAccess = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<IdentityKey, IdentityAccess> eldest) {
                    return size() > 1024;
                }
            });
    public CatalogService(JdbcTemplate jdbc, CatalogMapper mapper, SeedCatalog seeds, TenantMenuDefaults defaults) {
        this.defaults = defaults;
        this.jdbc = jdbc; this.mapper = mapper; this.seeds = seeds;
    }
    public record MenuPage(String key, String title, String icon) {}
    public record MenuGroup(String key, String label, String icon, List<MenuPage> pages) {}
    public record Identity(String id, String name, String username, String scope, String tenantCode,
                           String tenantName, List<String> roles, List<String> roleIds, List<String> menuKeys,
                           List<String> permissions, List<MenuGroup> menus, long permissionVersion) {}
    public record Assignment(String resourceKey, String tenantCode, String tenantName, String roleName) {}
    public record Catalog(List<Resource> resources, List<SeedCatalog.RouteOption> registeredRoutes, long permissionVersion,
                          List<Assignment> assignments, Set<String> builtins, Map<String,String> publication) {}
    public record ResourceInput(String key, String parentKey, String realm, String type, String title,
                                String routeKey, String permissionCode, String icon, int sortOrder,
                                boolean enabled, long version, String publication, List<String> tenantCodes) {}
    public record RoleOption(String id, String name) {}
    public record RoleView(String id, String name, boolean enabled, List<String> grants) {}
    public record GrantsInput(List<String> resourceKeys) {}

    public long permissionVersion() {
        return Objects.requireNonNull(jdbc.queryForObject("SELECT COALESCE(MAX(meta_value),0) FROM sys_meta WHERE meta_key='permission_version'", Long.class));
    }
    void bumpPermissions() {
        jdbc.update("INSERT INTO sys_meta(meta_key,meta_value) VALUES('permission_version',1) ON DUPLICATE KEY UPDATE meta_value=meta_value+1");
    }
    public List<Resource> resources() { return mapper.resources(); }
    private static Map<String, Resource> index(List<Resource> resources) {
        return resources.stream().collect(Collectors.toMap(Resource::key, Function.identity()));
    }
    private static boolean active(Resource resource, Map<String, Resource> all, Set<String> seen) {
        if (resource == null || !resource.enabled() || !seen.add(resource.key())) return false;
        return resource.parentKey().isEmpty() || active(all.get(resource.parentKey()), all, seen);
    }
    private List<String> roleIds(Principal principal) {
        return jdbc.queryForList("SELECT r.id FROM sys_role r JOIN sys_user_role ur ON ur.role_id=r.id WHERE ur.user_id=? AND r.tenant_code=? AND r.enabled=TRUE", String.class, principal.id(), principal.tenantCode());
    }
    private Map<String,String> publication() {
        Map<String,String> result = new HashMap<>();
        jdbc.query("SELECT resource_key,scope_mode FROM sys_resource_publication",
                (org.springframework.jdbc.core.RowCallbackHandler) r -> result.put(r.getString(1),r.getString(2)));
        return result;
    }
    // ALL is a live publication policy, including companies created after publication.
    // The scope of every ancestor must also allow the current company.
    private Set<String> tenantOpen(String tenantCode, List<Resource> resources) {
        Set<String> assigned = new HashSet<>();
        Map<String,String> scopes = new HashMap<>();
        jdbc.query("""
                SELECT resource_key,scope_mode FROM sys_resource_publication
                UNION ALL
                SELECT resource_key,NULL FROM sys_tenant_resource WHERE tenant_code=?
                """, (org.springframework.jdbc.core.RowCallbackHandler) row -> {
                    String scope=row.getString(2);
                    if(scope==null)assigned.add(row.getString(1));
                    else scopes.put(row.getString(1),scope);
                }, tenantCode);
        Map<String,Resource> all = index(resources);
        return resources.stream()
                .filter(resource -> "enterprise".equals(resource.realm()))
                .filter(resource -> availableToTenant(resource, all, scopes, assigned, new HashSet<>()))
                .map(Resource::key).collect(Collectors.toSet());
    }

    private boolean availableToTenant(Resource resource, Map<String,Resource> all, Map<String,String> scopes,
                                      Set<String> assigned, Set<String> seen) {
        if (resource == null || !resource.enabled() || !seen.add(resource.key())
                || !"enterprise".equals(resource.realm())) return false;
        String scope = scopes.get(resource.key());
        boolean published = switch (Objects.toString(scope, "")) {
            case "ALL" -> true;
            case "NONE" -> false;
            case "SELECTED" -> assigned.contains(resource.key());
            default -> "DIRECTORY".equals(resource.type()) || assigned.contains(resource.key());
        };
        return published && (resource.parentKey().isEmpty()
                || availableToTenant(all.get(resource.parentKey()), all, scopes, assigned, seen));
    }

    public List<Resource> effective(Principal principal) {
        if (principal.permissionVersion() >= 0
                && !org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            return identityAccess(principal, principal.permissionVersion()).resources();
        }
        return effective(principal, principal.platform()?List.of():roleIds(principal));
    }
    private List<Resource> effective(Principal principal, List<String> roleIds) {
        List<Resource> resources = resources();
        Map<String, Resource> all = index(resources);
        if (principal.platform()) return resources.stream().filter(r -> r.realm().equals("platform") && active(r, all, new HashSet<>())).toList();
        Set<String> opened = tenantOpen(principal.tenantCode(),resources);
        Set<String> grants = roleIds.contains(principal.tenantCode()+"-admin") ? opened : new HashSet<>(jdbc.queryForList("SELECT DISTINCT g.resource_key FROM sys_role_grant g JOIN sys_user_role ur ON ur.role_id=g.role_id JOIN sys_role r ON r.id=g.role_id WHERE ur.user_id=? AND r.tenant_code=? AND r.enabled=TRUE", String.class, principal.id(), principal.tenantCode()));
        return resources.stream().filter(r -> r.realm().equals(principal.realm()) && active(r, all, new HashSet<>()))
                .filter(r -> opened.contains(r.key()) && ("DIRECTORY".equals(r.type()) || grants.contains(r.key())))
                .filter(r -> !"BUTTON".equals(r.type()) || grants.contains(r.parentKey()))
                .toList();
    }
    public Identity identity(Principal principal) {
        long version = principal.permissionVersion();
        if (version < 0) version = permissionVersion();
        var access = identityAccess(principal, version);
        return new Identity(principal.id(), principal.name(), principal.username(), principal.realm(),
                principal.tenantCode(), principal.tenantName(), access.roles(), access.roleIds(),
                access.menuKeys(), access.permissions(), access.menus(), version);
    }

    private IdentityAccess identityAccess(Principal principal, long version) {
        var key = new IdentityKey(principal.id(), principal.realm(), principal.tenantCode(), version);
        // Authentication checks the session, account and current permission version for every request.
        // Only the derived menu/role data can be reused for that exact version.
        var access = identityAccess.get(key);
        if (access == null) {
            access = identityAccess(principal);
            if (permissionVersion() != version)
                throw new ApiException(401, "AUTH.PV.CHANGED", "授权已变更，请刷新会话");
            identityAccess.put(key, access);
        }
        return access;
    }

    private IdentityAccess identityAccess(Principal principal) {
        List<RoleOption> assignedRoles = principal.platform() ? List.of() : jdbc.query(
                "SELECT r.id,r.name FROM sys_role r JOIN sys_user_role ur ON ur.role_id=r.id WHERE ur.user_id=? AND r.tenant_code=? AND r.enabled=TRUE ORDER BY r.name",
                (rs,n)->new RoleOption(rs.getString(1),rs.getString(2)),principal.id(),principal.tenantCode());
        List<Resource> effective = effective(principal, assignedRoles.stream().map(RoleOption::id).toList());
        List<MenuGroup> menus = effective.stream().filter(r -> r.type().equals("DIRECTORY"))
                .map(directory -> new MenuGroup(directory.key(), directory.title(), directory.icon(), effective.stream()
                        .filter(r -> r.type().equals("PAGE") && r.parentKey().equals(directory.key()))
                        .map(r -> new MenuPage(r.routeKey(), r.title(), r.icon())).toList()))
                .filter(group -> !group.pages().isEmpty()).toList();
        List<String> roles = principal.platform() ? List.of("系统管理员") : assignedRoles.stream().map(RoleOption::name).toList();
        List<String> menuKeys = menus.stream().flatMap(g -> g.pages().stream()).map(MenuPage::key).toList();
        List<String> permissions = effective.stream().map(Resource::permissionCode).filter(Objects::nonNull).toList();
        return new IdentityAccess(roles, assignedRoles.stream().map(RoleOption::id).toList(), menuKeys, permissions, menus, effective);
    }
    public void require(Principal principal, String permission) {
        if (effective(principal).stream().noneMatch(r -> permission.equals(r.permissionCode()))) throw ApiException.forbidden();
    }
    public void platform(Principal principal, String permission) {
        if (!principal.platform()) throw ApiException.forbidden();
        require(principal, permission);
    }
    public Catalog catalog(Principal principal) {
        platform(principal, "menus:read");
        var assignments = jdbc.query("""
                SELECT tr.resource_key, t.code, t.name, r.name
                FROM sys_tenant_resource tr
                JOIN sys_tenant t ON t.code=tr.tenant_code
                LEFT JOIN (sys_role_grant g JOIN sys_role r ON r.id=g.role_id AND r.enabled=TRUE)
                ON g.resource_key=tr.resource_key AND r.tenant_code=t.code
                ORDER BY tr.resource_key, t.name, r.name
                """, (rs,n) -> new Assignment(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4)));
        var builtins = seeds.resources().stream().map(SeedCatalog.SeedResource::key).collect(Collectors.toSet());
        builtins.add("button-home-assistant");
        var scopes = publication();
        int companyCount = jdbc.queryForObject("SELECT COUNT(*) FROM sys_tenant",Integer.class);
        Map<String,Set<String>> companies = new HashMap<>();
        assignments.forEach(a -> companies.computeIfAbsent(a.resourceKey(),k->new HashSet<>()).add(a.tenantCode()));
        // 旧库中开通默认资源可能只覆盖部分已有公司，不能误报为指定公司，也不能自动扩大范围。
        for (String key : defaults.initialResources()) {
            boolean everyone = companies.getOrDefault(key, Set.of()).size() == companyCount;
            scopes.putIfAbsent(key, everyone || TenantMenuDefaults.REQUIRED.contains(key) ? "ALL" : "DEFAULT");
        }
        return new Catalog(resources(), seeds.routes(), permissionVersion(), assignments, builtins, scopes);
    }
    @Transactional
    public Resource saveResource(Principal principal, ResourceInput input) {
        platform(principal, "menus:edit");
        lockResourceTree();
        if (input == null || !Set.of("enterprise", "platform").contains(Objects.toString(input.realm(),"")) || !Set.of("DIRECTORY", "PAGE", "BUTTON").contains(Objects.toString(input.type(),""))) throw ApiException.bad("资源类型或身份域不正确");
        requireText(input.title(), 120, "资源名称");
        String key = input.key() == null || input.key().isBlank() ? "res-" + UUID.randomUUID() : input.key();
        requireText(key, 100, "资源编码");
        Map<String, Resource> all = index(resources());
        Resource old = all.get(key);
        String parent = Objects.toString(input.parentKey(), "");
        String route = blankToNull(input.routeKey());
        String permission = blankToNull(input.permissionCode());
        Resource parentResource = all.get(parent);
        if (old != null && (!old.realm().equals(input.realm()) || !old.type().equals(input.type()))) throw ApiException.bad("已有资源不能更改身份域或类型");
        if ("DIRECTORY".equals(input.type())) {
            if (!parent.isEmpty() || route != null || permission != null) throw ApiException.bad("目录只能位于一级，且无需路由和权限码");
        } else if ("PAGE".equals(input.type())) {
            if (parentResource == null || !"DIRECTORY".equals(parentResource.type()) || !input.realm().equals(parentResource.realm())) throw ApiException.bad("页面必须选择同一身份域的目录");
            if (route == null || !seeds.routes().stream().anyMatch(r -> r.key().equals(route) && r.realm().equals(input.realm()))) throw ApiException.bad("只能绑定已注册的前端页面");
            if (old != null && !Objects.equals(old.routeKey(), route)) throw ApiException.bad("已有页面路由不能更改");
            if (!Objects.equals(permission, route + ":read")) throw ApiException.bad("页面权限码必须与注册路由匹配");
        } else {
            if (parentResource == null || !"PAGE".equals(parentResource.type()) || !input.realm().equals(parentResource.realm()) || route != null) throw ApiException.bad("按钮必须选择同一身份域的页面");
            requireText(permission, 160, "权限码");
            if (!permission.startsWith(parentResource.routeKey() + ":")) throw ApiException.bad("按钮权限码须使用所属页面前缀");
            if (old != null && !Objects.equals(old.permissionCode(), permission)) throw ApiException.bad("已有按钮权限码不能更改");
        }
        if (permission != null && all.values().stream().anyMatch(r -> !r.key().equals(key) && permission.equalsIgnoreCase(r.permissionCode())))
            throw ApiException.bad("权限码已被占用");
        if (route != null && all.values().stream().anyMatch(r -> !r.key().equals(key) && route.equals(r.routeKey())))
            throw ApiException.bad("该页面已绑定，请在原页面编辑所属目录");
        if (old == null && (input.key() != null && !input.key().isBlank()))
            throw ApiException.bad("新资源编号由平台分配");
        if (parentResource != null && !active(parentResource, all, new HashSet<>())
                && (input.enabled() || old == null || !Objects.equals(old.parentKey(),parent)))
            throw ApiException.bad("请先启用上级资源");
        if (!input.enabled() && (Set.of("page-overview", "page-menus", "button-menus-edit", "page-home", "page-access", "button-access-edit").contains(key)
                || all.values().stream().anyMatch(r -> r.parentKey().equals(key) && Set.of("home", "overview", "menus", "access").contains(Objects.toString(r.routeKey(), ""))))) throw ApiException.bad("登录工作台及平台菜单维护资源必须保持启用");
        String icon = blankToNull(input.icon()) == null ? "Document" : input.icon();
        requireText(icon, 64, "图标");
        if (old == null) {
            jdbc.update("INSERT INTO sys_resource(resource_key,parent_key,realm,resource_type,title,route_key,permission_code,icon,sort_order,enabled) VALUES(?,?,?,?,?,?,?,?,?,?)", key,parent,input.realm(),input.type(),input.title(),route,permission,icon,input.sortOrder(),input.enabled());
        } else if (jdbc.update("UPDATE sys_resource SET parent_key=?,title=?,icon=?,sort_order=?,enabled=?,version=version+1 WHERE resource_key=? AND version=?",parent,input.title(),icon,input.sortOrder(),input.enabled(),key,input.version()) != 1) throw ApiException.conflict("菜单资源已变更，请刷新");

        if ("enterprise".equals(input.realm())) {
            if (Set.of("page-home","page-access").contains(key) && !"ALL".equals(publication().getOrDefault(parent,"ALL")))
                throw ApiException.bad("基础管理入口只能放在面向全部公司的目录下");
            if (input.publication()!=null) {
                publish(key,input.type(),parent,input.publication(),input.tenantCodes());
                audit(principal,"RESOURCE_TENANTS_SAVE",key);
            }
        } else if (input.publication()!=null) throw ApiException.bad("平台资源不能向企业发布");
        bumpPermissions();
        audit(principal, "RESOURCE_SAVE", key);
        return resources().stream().filter(r -> r.key().equals(key)).findFirst().orElseThrow();
    }
    private void lockResourceTree() {
        jdbc.queryForObject("SELECT meta_value FROM sys_meta WHERE meta_key='permission_version' FOR UPDATE", Long.class);
    }
    @Transactional
    public void deleteResource(Principal principal, String key, long version) {
        platform(principal, "menus:edit");
        lockResourceTree();
        var all=index(resources());
        var resource=all.get(key);
        if(resource==null)throw ApiException.bad("菜单资源不存在");
        if(Set.of("page-overview","page-menus","button-menus-edit","page-home","page-access","button-access-edit").contains(key))
            throw ApiException.bad("系统必需资源不可删除");
        if(all.values().stream().anyMatch(r->key.equals(r.parentKey())))
            throw ApiException.bad("请先移动或删除下级资源");
        if(jdbc.update("DELETE FROM sys_resource WHERE resource_key=? AND version=?",key,version)!=1)
            throw ApiException.conflict("菜单资源已变更，请刷新");
        jdbc.update("DELETE FROM sys_role_grant WHERE resource_key=?",key);
        jdbc.update("DELETE FROM sys_tenant_resource WHERE resource_key=?",key);
        jdbc.update("DELETE FROM sys_resource_publication WHERE resource_key=?",key);
        bumpPermissions();
        audit(principal,"RESOURCE_DELETE",key);
    }
    // Both management screens need read access to account/role relationships.
    void requireTenantManagementRead(Principal principal) {
        if (principal.platform() || effective(principal).stream().noneMatch(r ->
                "access:read".equals(r.permissionCode()) || "users:read".equals(r.permissionCode())))
            throw ApiException.forbidden();
    }

    public List<RoleView> roles(Principal principal) {
        requireTenantManagementRead(principal);
        return tenantRoles(principal, false);
    }

    public List<RoleView> workflowRoles(Principal principal) {
        if (principal.platform()) throw ApiException.forbidden();
        require(principal, "flow:read");
        return tenantRoles(principal, true);
    }

    private List<RoleView> tenantRoles(Principal principal, boolean openedOnly) {
        Map<String,List<String>> grants = new HashMap<>();
        jdbc.query("""
                SELECT g.role_id,g.resource_key FROM sys_role_grant g JOIN sys_role r ON g.role_id=r.id
                WHERE r.tenant_code=? ORDER BY g.resource_key
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs ->
                grants.computeIfAbsent(rs.getString(1),k->new ArrayList<>()).add(rs.getString(2)),principal.tenantCode());
        List<Resource> items = resources();
        Set<String> opened = tenantOpen(principal.tenantCode(),items);
        grants.put(principal.tenantCode()+"-admin", items.stream()
                .filter(r -> !"DIRECTORY".equals(r.type()) && opened.contains(r.key()))
                .map(Resource::key).toList());
        if (openedOnly) grants.replaceAll((role, keys) -> keys.stream().filter(opened::contains).toList());
        return jdbc.query("SELECT id,name,enabled FROM sys_role WHERE tenant_code=? ORDER BY name,id",
                (rs,n)->new RoleView(rs.getString(1),rs.getString(2),rs.getBoolean(3),grants.getOrDefault(rs.getString(1),List.of())),principal.tenantCode());
    }
    public List<Resource> openedResources(Principal principal) {
        requireTenantManagementRead(principal);
        List<Resource> resources = resources();
        Set<String> opened = tenantOpen(principal.tenantCode(), resources); Map<String,Resource> all = index(resources);
        return resources.stream().filter(r -> r.realm().equals("enterprise") && active(r,all,new HashSet<>()))
                .filter(r -> opened.contains(r.key())).toList();
    }
    @Transactional
    public void saveGrants(Principal principal,String roleId, GrantsInput input) {
        if (principal.platform()) throw ApiException.forbidden();
        require(principal,"access:edit");
        if (roleIds(principal).contains(roleId)) throw ApiException.bad("不能修改本人正在使用的角色");
        if (roleId.equals(principal.tenantCode()+"-admin")) throw ApiException.bad("保留管理员角色不可修改");
        Long count=jdbc.queryForObject("SELECT COUNT(*) FROM sys_role WHERE id=? AND tenant_code=?",Long.class,roleId,principal.tenantCode());
        if (count == null || count != 1) throw ApiException.forbidden();
        Set<String> allowed = openedResources(principal).stream().filter(r->!r.type().equals("DIRECTORY")).map(Resource::key).collect(Collectors.toSet());
        Set<String> grantable = new HashSet<>(effective(principal).stream().map(Resource::key).toList()); allowed.retainAll(grantable);
        Set<String> current = new HashSet<>(jdbc.queryForList("SELECT resource_key FROM sys_role_grant WHERE role_id=?",String.class,roleId));
        current.retainAll(openedResources(principal).stream().map(Resource::key).toList());
        if (!allowed.containsAll(current)) throw ApiException.forbidden();
        Set<String> selected = new HashSet<>(input.resourceKeys() == null ? List.of() : input.resourceKeys());
        if (!allowed.containsAll(selected)) throw ApiException.forbidden();
        Map<String,Resource> all = index(resources());
        for (String key : selected) if (all.get(key).type().equals("BUTTON") && !selected.contains(all.get(key).parentKey())) throw ApiException.bad("按钮权限需要同时授予所属页面");
        if (!selected.contains("page-home")) throw ApiException.bad("角色必须保留工作台入口");
        jdbc.update("DELETE FROM sys_role_grant WHERE role_id=?",roleId);
        jdbc.batchUpdate("INSERT INTO sys_role_grant(role_id,resource_key) VALUES(?,?)",
                selected.stream().map(key -> new Object[]{roleId,key}).toList());
        bumpPermissions(); audit(principal,"ROLE_GRANT",roleId);
    }
    public record TenantOption(String code,String name,boolean enabled) {}
    public record TenantsInput(List<String> tenantCodes) {}
    public List<TenantOption> tenantOptions(Principal principal) {
        platform(principal,"menus:read");
        return jdbc.query("SELECT code,name,enabled FROM sys_tenant ORDER BY code",(rs,n)->new TenantOption(rs.getString(1),rs.getString(2),rs.getBoolean(3)));
    }
    public List<String> resourceTenants(Principal principal,String key) {
        platform(principal,"menus:read");
        return jdbc.queryForList("SELECT tenant_code FROM sys_tenant_resource WHERE resource_key=? ORDER BY tenant_code",String.class,key);
    }
    @Transactional
    public void saveResourceTenants(Principal principal,String key,TenantsInput input) {
        platform(principal,"menus:edit");
        Resource resource=index(resources()).get(key);
        if(resource==null || !resource.realm().equals("enterprise") || resource.type().equals("DIRECTORY")) throw ApiException.bad("请选择企业页面或按钮资源");
        if (resource.type().equals("BUTTON") && input.tenantCodes()!=null &&
                !resourceTenants(principal, resource.parentKey()).containsAll(input.tenantCodes()))
            throw ApiException.bad("请先向对应租户开放所属页面");
        publish(key,resource.type(),resource.parentKey(), input.tenantCodes()==null||input.tenantCodes().isEmpty()?"NONE":"SELECTED",input.tenantCodes());
        jdbc.update("UPDATE sys_resource SET version=version+1 WHERE resource_key=?",key);
        bumpPermissions();audit(principal,"RESOURCE_TENANTS_SAVE",key);
    }

    private void publish(String key,String type,String parent,String mode,List<String> codes) {
        if(!Set.of("ALL","SELECTED","NONE").contains(mode))throw ApiException.bad("发布范围不正确");
        Set<String> all = new HashSet<>(jdbc.queryForList("SELECT code FROM sys_tenant", String.class));
        Set<String> selected = new HashSet<>();
        if ("ALL".equals(mode)) selected.addAll(all);
        if ("SELECTED".equals(mode)) {
            if(codes==null || codes.isEmpty() || !all.containsAll(codes)) throw ApiException.bad("请选择有效的公司");
            selected.addAll(codes);
        }
        if (!"ALL".equals(mode) && (TenantMenuDefaults.REQUIRED.contains(key) || resources().stream()
                .anyMatch(r -> key.equals(r.parentKey()) && TenantMenuDefaults.REQUIRED.contains(r.key()))))
            throw ApiException.bad("工作台和角色管理必须面向全部公司");
        if ("BUTTON".equals(type) && mode.equals("SELECTED") && !jdbc.queryForList(
                "SELECT tenant_code FROM sys_tenant_resource WHERE resource_key=?",String.class,parent).containsAll(selected))
            throw ApiException.bad("请先向对应公司开放所属页面");
        if ("PAGE".equals(type)) {
            for(String code:jdbc.queryForList("SELECT tenant_code FROM sys_tenant_resource WHERE resource_key=?",String.class,key)) {
                if (selected.contains(code)) continue;
                jdbc.update("""
                    DELETE FROM sys_tenant_resource WHERE tenant_code=? AND resource_key IN
                    (SELECT r.resource_key FROM sys_resource r LEFT JOIN sys_resource_publication p ON p.resource_key=r.resource_key
                    WHERE r.parent_key=? AND (p.scope_mode IS NULL OR p.scope_mode<>'ALL'))
                    """,code,key);
            }
        }
        jdbc.update("INSERT INTO sys_resource_publication(resource_key,scope_mode) VALUES(?,?) ON DUPLICATE KEY UPDATE scope_mode=?",key,mode,mode);
        jdbc.update("DELETE FROM sys_tenant_resource WHERE resource_key=?",key);
        if (!selected.isEmpty() && (!"DIRECTORY".equals(type)||!"ALL".equals(mode))) {
            jdbc.batchUpdate("INSERT INTO sys_tenant_resource(tenant_code,resource_key) VALUES(?,?)",
                    selected.stream().map(code->new Object[]{code,key}).toList());
            if (!"DIRECTORY".equals(type))
                jdbc.batchUpdate("INSERT IGNORE INTO sys_role_grant(role_id,resource_key) SELECT id,? FROM sys_role WHERE id=? AND tenant_code=?",
                        selected.stream().map(code->new Object[]{key,code+"-admin",code}).toList());
        }
    }
    public void audit(Principal principal, String action, String target) {
        jdbc.update("INSERT INTO sys_audit_log(id,realm,tenant_code,user_id,action,target) VALUES(?,?,?,?,?,?)", UUID.randomUUID().toString(),principal.realm(),principal.tenantCode(),principal.id(),action,target);
    }
    static String blankToNull(String value) { return value == null || value.isBlank() ? null : value; }
    static void requireText(String value, int max, String label) { if (value == null || value.isBlank() || value.length() > max) throw ApiException.bad(label + "不能为空且长度不能超过" + max); }
}





